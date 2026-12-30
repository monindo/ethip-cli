package com.monindo.protocol.ethip.cli.ui;

import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.json.JsonException;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * What the page remembers of a person on this computer, from one start to the next, in {@code <state dir>/ui.json}:
 * the theme, the help panel, the interval of Live, and the sites and devices opened last. It has a fixed list of
 * fields, each with its form, so no key, password or value of a device can get into the file. A file that is not valid
 * counts as empty. Thread-safe.
 */
final class UiMemory {

    /** The schema of the file. */
    static final String SCHEMA = "ethip-ui-memory/1";
    /** The file name. */
    static final String FILE = "ui.json";
    /** The largest file, in bytes. */
    static final long MAX_BYTES = 1L << 20;
    /** The most sites and devices that are kept. */
    static final int MAX_RECENT = 8;
    /** The intervals of Live that the page offers. */
    static final List<String> INTERVALS = List.of("500ms", "1s", "2s", "5s", "10s", "30s", "1m");
    private static final Set<String> THEMES = Set.of("light", "dark");
    private static final Pattern SITE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
    private static final Pattern DEVICE = Pattern.compile("[^\\p{Cntrl}\\u2028\\u2029]{1,256}");
    private static final Pattern PLACE = Pattern.compile("[a-z]{1,20}(/[a-z]{1,20})?");

    /**
     * A site or a device that the person opened.
     *
     * @param site the name of the site, or {@code null} for a device without a site
     * @param device the device that was open last, or {@code null}
     * @param place the view and the tab, or {@code null}
     * @param time when it was open last
     */
    record Recent(String site, String device, String place, String time) {

        boolean valid() {
            return (site != null || device != null) && (site == null || SITE.matcher(site).matches())
                    && (device == null || DEVICE.matcher(device).matches())
                    && (place == null || PLACE.matcher(place).matches()) && time(time);
        }

        private static boolean time(String t) {
            try {
                return t != null && Instant.parse(t) != null;
            } catch (DateTimeParseException e) {
                return false;
            }
        }

        /** Whether both are the same site, or the same device without a site. */
        boolean same(Recent o) {
            return site == null ? o.site == null && device.equals(o.device) : site.equals(o.site);
        }
    }

    /**
     * What the file holds.
     *
     * @param theme {@code light}, {@code dark} or {@code null}
     * @param help whether the help panel is open
     * @param live the interval of Live, or {@code null}
     * @param lastSite the site that was open last, or {@code null}
     * @param recent the sites and devices, the last one first
     */
    record Content(String theme, boolean help, String live, String lastSite, List<Recent> recent) {

        static final Content EMPTY = new Content(null, false, null, null, List.of());

        Content {
            recent = List.copyOf(recent);
        }

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("schema", SCHEMA);
            m.put("theme", theme);
            m.put("help", help);
            m.put("live", live);
            m.put("lastSite", lastSite);
            m.put("recent", recent.stream().map(r -> {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("site", r.site());
                x.put("device", r.device());
                x.put("place", r.place());
                x.put("time", r.time());
                return (Object) x;
            }).toList());
            return m;
        }
    }

    private final Path file;
    private final Clock clock;
    private Content content;
    private String problem;
    /** After "Forget": nothing is noted until the person opens another site or device. */
    private Recent forgotten;

    /** Reads the memory of a state directory. */
    UiMemory(Path state, Clock clock) {
        this.file = state.resolve(FILE);
        this.clock = clock;
        Found found = read();
        content = found.content();
        problem = found.problem();
    }

    /** The file. */
    Path file() {
        return file;
    }

    /** What the memory holds. */
    synchronized Content content() {
        return content;
    }

    /** Why the file was not used or not written, or {@code null}. */
    synchronized String problem() {
        return problem;
    }

    /** What the file holds now, and why it cannot be used. */
    private record Found(Content content, String problem) { }

    private Found read() {
        String problem;
        if (!Files.exists(file)) {
            return new Found(Content.EMPTY, null);
        }
        try {
            Map<String, Object> m = JsonReader.readObject(SecureFiles.read(file, MAX_BYTES));
            if (SCHEMA.equals(m.get("schema")) && m.get("recent") instanceof List<?> l) {
                List<Recent> recent = new ArrayList<>();
                for (Object o : l) {
                    if (o instanceof Map<?, ?> r) {
                        Recent x = new Recent(text(r.get("site")), text(r.get("device")), text(r.get("place")),
                                text(r.get("time")));
                        if (x.valid() && recent.size() < MAX_RECENT) {
                            recent.add(x);
                        }
                    }
                }
                String theme = text(m.get("theme"));
                String live = text(m.get("live"));
                String last = text(m.get("lastSite"));
                return new Found(new Content(theme != null && THEMES.contains(theme) ? theme : null,
                        Boolean.TRUE.equals(m.get("help")), live != null && INTERVALS.contains(live) ? live : null,
                        last != null && SITE.matcher(last).matches() ? last : null, recent), null);
            }
            problem = "the file has another form";
        } catch (IOException e) {
            problem = SecureFiles.reason(e);
        } catch (JsonException e) {
            problem = "the file is not JSON";
        }
        return new Found(Content.EMPTY, problem);
    }

    private static String text(Object o) {
        return o instanceof String s ? s : null;
    }

    /** Changes one part of the file as it is now: another page of this person can write it too. */
    private synchronized void change(UnaryOperator<Content> change) {
        try {
            Found[] done = new Found[1];
            boolean held = SecureFiles.exclusive(file.resolveSibling(FILE + ".lock"), () -> {
                // A file that cannot be read is replaced, and the page says so.
                Found now = read();
                Content next = change.apply(now.content());
                SecureFiles.write(file, Json.write(next.json(), true) + "\n");
                done[0] = new Found(next, now.problem());
                return true;
            });
            Found found = held ? done[0] : new Found(change.apply(content), "another program holds it");
            content = found.content();
            problem = problem != null && found.problem() == null ? problem : found.problem();
        } catch (IOException e) {
            content = change.apply(content);
            problem = "it cannot be written: " + SecureFiles.reason(e);
        }
    }

    /**
     * Notes a choice of the person.
     *
     * @param key {@code theme}, {@code help} or {@code live}
     * @param value its value
     * @throws IllegalArgumentException if the value has another form
     */
    synchronized void set(String key, Object value) {
        switch (key) {
            case "theme" -> {
                String v = one(key, value, THEMES);
                change(c -> new Content(v, c.help(), c.live(), c.lastSite(), c.recent()));
            }
            case "live" -> {
                String v = one(key, value, INTERVALS);
                change(c -> new Content(c.theme(), c.help(), v, c.lastSite(), c.recent()));
            }
            case "help" -> {
                if (!(value instanceof Boolean v)) {
                    throw new IllegalArgumentException("'help' is true or false");
                }
                change(c -> new Content(c.theme(), v, c.live(), c.lastSite(), c.recent()));
            }
            default -> throw new IllegalArgumentException("the memory does not keep this");
        }
    }

    private static String one(String key, Object value, java.util.Collection<String> choices) {
        if (value instanceof String s && choices.contains(s)) {
            return s;
        }
        throw new IllegalArgumentException("'" + key + "' has another value");
    }

    /**
     * Notes where the person is.
     *
     * @param site the open site, or {@code null}
     * @param device the open device, or {@code null}
     * @param place the view and the tab
     * @throws IllegalArgumentException if a text has another form
     */
    synchronized void visit(String site, String device, String place) {
        if (site == null && device == null) {
            return;
        }
        Recent r = new Recent(site, device, place, clock.instant().toString());
        if (!r.valid()) {
            throw new IllegalArgumentException("the place has another form");
        }
        if (forgotten != null && forgotten.same(r)) {
            return;
        }
        forgotten = null;
        change(c -> {
            List<Recent> all = new ArrayList<>(List.of(r));
            c.recent().stream().filter(x -> !x.same(r)).limit(MAX_RECENT - 1L).forEach(all::add);
            return new Content(c.theme(), c.help(), c.live(), site != null ? site : c.lastSite(), all);
        });
    }

    /** Empties the list of the sites and devices. The place that is open now does not come back by itself. */
    synchronized void forget() {
        forgotten = content.recent().isEmpty() ? forgotten : content.recent().getFirst();
        change(c -> new Content(c.theme(), c.help(), c.live(), null, List.of()));
    }
}
