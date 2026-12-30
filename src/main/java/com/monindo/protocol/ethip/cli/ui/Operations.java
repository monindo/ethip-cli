package com.monindo.protocol.ethip.cli.ui;

import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.safety.Change;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The operations of the web page. Each one runs one command of the CLI: the table gives its name, its arguments with
 * their bounds, and the option that each argument becomes. The page sends a name and arguments, never a command line.
 * This table is for a person at the page only: the tools of the MCP server have their own.
 */
final class Operations {

    /** The most characters of a text argument. */
    static final int MAX_TEXT = 1024;
    private static final Pattern DURATION = Pattern.compile("[0-9]{1,9}(ms|s|m|h|d)");
    private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9_@%+=:,./\\[\\]-]+");
    /** The operations whose command writes files. */
    private static final Set<String> WRITERS = Set.of("survey", "snapshot", "tags-export", "checkout", "probe",
            "probe-write");
    /** The services of this computer. They go on when the site changes. */
    private static final Set<String> SERVICES = Set.of("sim", "serve", "serve-check");
    /** The operations that need no site: they stay on this computer. */
    private static final Set<String> HOME = Set.of("sites", "site-show", "site-add", "site-set", "site-use",
            "site-remove", "skills", "skill-show", "skills-install", "skills-update", "skills-remove", "completion",
            "describe", "reference", "version");
    /** The changes that need the name of the device, typed by the person. */
    private static final Set<String> STRONG = Set.of("reset", "io-run", "io-idle", "io-listen-only");
    private static final Pattern COPY = Pattern.compile("(^|=)in[0-9]+/");
    private static final Duration SHORT = Duration.ofMinutes(10);
    private static final Duration HOUR = Duration.ofHours(1);
    /** An I/O connection of one hour, and the time of the answer before it. */
    private static final Duration IO_LIMIT = Duration.ofMinutes(75);
    private static final Duration LONG = Duration.ofHours(12);
    private static final Duration DAY = Duration.ofHours(24);

    /** The type of an argument. A FILE is the identifier of a file of the session, never a path. */
    enum Kind { TEXT, TEXTS, INTEGER, DURATION, FLAG, CHOICE, FILE, CONFIG }

    /** What an operation can do, and how it asks. */
    enum Mode {
        /** It only reads: the command runs with the read-only lock. */
        READ,
        /** It changes files of this computer, or opens a port: no device changes. */
        LOCAL,
        /** A short change of a device in two requests: a plan, then the send of that plan only. */
        PLAN,
        /** A long job that can change a device: it asks in the job, and waits for the answer. */
        ASK
    }

    /** What the command writes on its standard output. */
    enum Output {
        /** One JSON document. */
        JSON,
        /** One JSON document a line, as it goes, with the output {@code jsonl}. */
        LINES,
        /** The same, for a command that calls it {@code json}. */
        JSON_LINES,
        /** A text. */
        TEXT,
        /** Lines of text, as it goes. */
        LOG;

        /** Whether the job gives data until it ends. */
        boolean stream() {
            return this == LINES || this == JSON_LINES || this == LOG;
        }
    }

    /**
     * An argument.
     *
     * @param name its name in the request
     * @param kind its type
     * @param required whether a request must give it
     * @param option the option of the command, or {@code null} for a parameter in position
     * @param min the smallest number, or the fewest items
     * @param max the largest number, the most items, or the most milliseconds
     * @param choices the values of a CHOICE
     */
    record Arg(String name, Kind kind, boolean required, String option, long min, long max, List<String> choices) {

        Arg(String name, Kind kind, boolean required, String option, long min, long max) {
            this(name, kind, required, option, min, max, List.of());
        }
    }

    /**
     * An operation.
     *
     * @param name its name in a request
     * @param command the words of the command, with the options that never change
     * @param mode what it can do
     * @param output what it writes
     * @param settings whether the settings of the session go to the command
     * @param limit the longest time of one job
     * @param args the arguments, those in position in the order of the command
     */
    record Operation(String name, List<String> command, Mode mode, Output output, boolean settings, Duration limit,
            List<Arg> args) {

        /** Whether it can change a device. */
        boolean change() {
            return mode == Mode.PLAN || mode == Mode.ASK;
        }

        /** Whether it runs a service of this computer, which goes on when the site changes. */
        boolean service() {
            return SERVICES.contains(name);
        }

        /** Whether it can run before the person chose a site: it sends nothing to a device. */
        boolean home() {
            return HOME.contains(name);
        }

        /** Whether the job has its own directory: the command reads files of the session, or writes files. */
        boolean directory() {
            return WRITERS.contains(name) || args.stream().anyMatch(a -> a.kind() == Kind.FILE);
        }
    }

    /**
     * The checked arguments of a request.
     *
     * @param options the options
     * @param positionals the parameters in position
     * @param files the identifiers of the files that the command reads, in the order of the arguments
     */
    record Call(List<String> options, List<String> positionals, List<String> files) {
    }

    /** Gives the name of a file in the directory of the job, or the path of a serve configuration. */
    interface Names {

        /** The name that the command gets for a file of the session. */
        String file(String id);

        /** The path that the person gave to the command {@code ui}. */
        String config(long index);
    }

    private static final Arg DEVICE = new Arg("device", Kind.TEXT, true, null, 1, MAX_TEXT);
    private static final Arg SLOT = new Arg("slot", Kind.INTEGER, false, "--slot", 0, Limits.MAX_SLOT);
    private static final Arg NAME = new Arg("name", Kind.TEXT, true, null, 1, MAX_TEXT);
    private static final Arg PATH = new Arg("path", Kind.TEXT, true, null, 1, MAX_TEXT);
    private static final Arg TYPE = new Arg("type", Kind.TEXT, false, "--type", 1, 32);
    private static final Arg VALUES = new Arg("values", Kind.TEXTS, true, null, 1, Limits.MAX_WRITE_VALUES);
    private static final Arg INSTANCE = new Arg("instance", Kind.INTEGER, true, null, 0, 0xFFFFFFFFL);
    private static final Arg INPUT = new Arg("input", Kind.TEXT, true, "--input", 1, 32);
    private static final Arg RPI = new Arg("rpi", Kind.DURATION, false, "--rpi", 1, 10_000);
    private static final Arg CONFIGURATION = new Arg("config", Kind.INTEGER, false, "--config", 0, 0xFFFFFFFFL);
    private static final Arg IO_TIME = new Arg("duration", Kind.DURATION, false, "--duration", 1,
            Duration.ofHours(1).toMillis());
    private static final Arg SESSION = new Arg("session", Kind.TEXT, false, "--session", 1, 64);
    private static final Arg SITE = new Arg("name", Kind.TEXT, true, null, 1, 64);
    private static final Arg DESCRIPTION = new Arg("description", Kind.TEXT, false, "--description", 1, 200);
    private static final Arg FIRST = new Arg("first", Kind.FILE, true, null, 1, 1);
    private static final Arg SECOND = new Arg("second", Kind.FILE, true, null, 1, 1);
    private static final Arg RUN_TIME = new Arg("duration", Kind.DURATION, false, "--duration", 1,
            DAY.toMillis());
    private static final Arg SKILLS = new Arg("skills", Kind.TEXTS, false, null, 1, 32);
    private static final Arg AGENT = choice("agent", "--agent", "auto", "claude", "generic");
    private static final Arg SCOPE = choice("scope", "--scope", "project", "user");
    private static final Arg FORCE = flag("force", "--force");
    /** The list of the files comes first: the page shows it before the change. */
    private static final Arg DRY = flag("dry", "--dry-run");

    /** Every operation. */
    static final List<Operation> ALL = List.of(
            // Network
            read("discover", List.of("discover"),
                    new Arg("wait", Kind.DURATION, false, "--wait", 1, Duration.ofSeconds(60).toMillis())),
            new Operation("survey", List.of("survey"), Mode.READ, Output.JSON, true, HOUR, List.of(
                    choice("snapshots", "--snapshots", "snapshots"),
                    new Arg("devices", Kind.TEXTS, false, null, 1, 256))),
            read("ping", List.of("ping"), DEVICE, SLOT, new Arg("count", Kind.INTEGER, false, "--count", 1, 100)),
            read("doctor", List.of("doctor")),
            // Device
            read("identify", List.of("identify"), DEVICE, SLOT),
            read("health", List.of("audit", "health"), DEVICE, SLOT),
            read("network", List.of("network"), DEVICE, SLOT),
            read("chassis", List.of("chassis"), DEVICE,
                    new Arg("slots", Kind.INTEGER, false, "--slots", 1, Limits.MAX_SLOT + 1L)),
            plan("reset", List.of("reset"), DEVICE, SLOT,
                    new Arg("type", Kind.INTEGER, false, "--type", 0, 2)),
            // Tags
            read("tags", List.of("tags", "list"), DEVICE, SLOT),
            read("programs", List.of("programs"), DEVICE, SLOT),
            read("template", List.of("template"), DEVICE, SLOT, NAME),
            read("read", List.of("read"), DEVICE, SLOT, elements(), names()),
            plan("write", List.of("write"), DEVICE, SLOT, TYPE, NAME, VALUES),
            new Operation("watch", List.of("watch"), Mode.READ, Output.LINES, true, LONG, List.of(DEVICE, SLOT,
                    new Arg("poll", Kind.DURATION, false, "--poll", Limits.MIN_PERIOD.toMillis(), HOUR.toMillis()),
                    new Arg("duration", Kind.DURATION, false, "--duration", 1, LONG.toMillis()),
                    new Arg("count", Kind.INTEGER, false, "--count", 1, 1_000_000), names())),
            // Objects
            read("objects", List.of("objects"), DEVICE, SLOT),
            read("attr-get", List.of("attr", "get"), DEVICE, SLOT, PATH),
            read("attr-list", List.of("attr", "list"), DEVICE, SLOT, PATH),
            plan("attr-set", List.of("attr", "set"), DEVICE, SLOT, TYPE,
                    new Arg("hex", Kind.TEXT, false, "--hex", 1, MAX_TEXT), PATH,
                    new Arg("value", Kind.TEXT, false, null, 1, MAX_TEXT)),
            read("assembly-get", List.of("assembly", "get"), DEVICE, SLOT, INSTANCE),
            plan("assembly-set", List.of("assembly", "set"), DEVICE, SLOT, INSTANCE,
                    new Arg("data", Kind.TEXT, true, null, 1, 2 * MAX_TEXT)),
            // The command decides whether the service is a known read: then there is no plan, and an answer at once.
            plan("service", List.of("service"), DEVICE, SLOT,
                    new Arg("data", Kind.TEXT, false, "--data", 1, 2 * MAX_TEXT),
                    new Arg("service", Kind.TEXT, true, null, 1, 32), PATH),
            // PCCC
            read("pccc-read", List.of("pccc", "read"), DEVICE, SLOT, elements(), names()),
            plan("pccc-write", List.of("pccc", "write"), DEVICE, SLOT, TYPE, NAME, VALUES),
            // I/O
            new Operation("io-listen", List.of("io", "listen"), Mode.ASK, Output.JSON_LINES, true, IO_LIMIT, List.of(
                    DEVICE, SLOT, INPUT, RPI, IO_TIME, CONFIGURATION,
                    new Arg("heartbeat", Kind.INTEGER, true, "--heartbeat", 0, 0xFFFFFFFFL),
                    flag("listenOnly", "--listen-only"))),
            new Operation("io-run", List.of("io", "run"), Mode.ASK, Output.JSON_LINES, true, IO_LIMIT, List.of(
                    DEVICE, SLOT, INPUT, RPI, IO_TIME, CONFIGURATION,
                    new Arg("outputs", Kind.TEXT, true, "--outputs", 1, 32),
                    new Arg("data", Kind.TEXT, false, "--data", 1, 2 * MAX_TEXT), flag("run", "--run"))),
            // Compare
            read("snapshot", List.of("snapshot", "--file=snapshot.json"), DEVICE, SLOT),
            read("diff", List.of("diff"), FIRST, SECOND),
            read("diff-live", List.of("diff", "--live"), SLOT, FIRST, DEVICE),
            new Operation("tags-export", List.of("tags", "export"), Mode.READ, Output.JSON, true, SHORT, List.of(
                    DEVICE, SLOT, new Arg("file", Kind.CHOICE, true, "--file", 1, 1,
                            List.of("tags.csv", "tags.json")))),
            read("tags-check", List.of("tags", "check"), FIRST),
            read("tags-diff", List.of("tags", "diff"), FIRST, SECOND),
            read("tags-diff-live", List.of("tags", "diff", "--live"), SLOT, FIRST, DEVICE),
            plan("restore", List.of("restore"), SLOT, DEVICE, FIRST, names()),
            // Changes
            read("audit-log", List.of("audit", "log"), SESSION,
                    new Arg("last", Kind.INTEGER, false, "--last", 1, 10_000)),
            plan("undo", List.of("undo"), SESSION),
            new Operation("checkout", List.of("checkout", "--report=report.md", "--junit=junit.xml"), Mode.ASK,
                    Output.JSON, true, LONG, List.of(FIRST)),
            // Checks
            new Operation("probe", List.of("probe"), Mode.ASK, Output.JSON, true, HOUR, List.of(DEVICE, SLOT,
                    many("tags", "--tag"), many("pccc", "--pccc"), many("io", "--io"), RPI,
                    flag("noConnections", "--no-connections"))),
            new Operation("probe-write", List.of("probe-write"), Mode.ASK, Output.JSON, true, HOUR, List.of(DEVICE,
                    SLOT, many("tags", "--tag"), many("pccc", "--pccc"), many("plc5", "--plc5"),
                    many("attributes", "--attribute"), new Arg("outputs", Kind.TEXT, false, "--outputs", 1, 32),
                    new Arg("input", Kind.TEXT, false, "--input", 1, 32), CONFIGURATION,
                    new Arg("data", Kind.TEXT, false, "--data", 1, 2 * MAX_TEXT), flag("reset", "--reset"))),
            // Devices to run
            new Operation("sim", List.of("sim"), Mode.LOCAL, Output.LOG, true, DAY, List.of(
                    new Arg("tags", Kind.FILE, false, "--tags", 1, 1),
                    new Arg("from", Kind.FILE, false, "--from", 1, 1),
                    new Arg("bind", Kind.TEXT, true, "--bind", 1, 256),
                    new Arg("allowWrite", Kind.TEXTS, false, "--allow-write", 1, Limits.MAX_ALLOWED_NETWORKS),
                    new Arg("name", Kind.TEXT, false, "--name", 1, 32),
                    flag("acceptExtraData", "--accept-extra-data"), RUN_TIME)),
            new Operation("serve", List.of("serve"), Mode.LOCAL, Output.LOG, true, DAY, List.of(
                    new Arg("file", Kind.CONFIG, true, null, 0, 1000), flag("watchConfig", "--watch-config"),
                    new Arg("metrics", Kind.TEXT, false, "--metrics", 1, 256),
                    new Arg("metricsAllowFrom", Kind.TEXTS, false, "--metrics-allow-from", 1,
                            Limits.MAX_ALLOWED_NETWORKS), RUN_TIME)),
            new Operation("serve-check", List.of("serve", "--check"), Mode.LOCAL, Output.JSON, true, SHORT,
                    List.of(new Arg("file", Kind.CONFIG, true, null, 0, 1000))),
            // Settings
            read("sites", List.of("site", "list")),
            read("site-show", List.of("site", "show"), SITE),
            new Operation("site-add", List.of("site", "add"), Mode.LOCAL, Output.JSON, false, SHORT, List.of(
                    new Arg("broadcast", Kind.TEXT, false, "--broadcast", 1, 256),
                    new Arg("originator", Kind.TEXT, false, "--originator", 1, 64),
                    new Arg("timeout", Kind.TEXT, false, "--timeout", 1, 32), flag("readOnly", "--read-only"),
                    new Arg("devices", Kind.TEXTS, false, "--device", 1, 256), DESCRIPTION, SITE)),
            local("site-set", List.of("site", "set"),
                    new Arg("broadcast", Kind.TEXT, false, "--broadcast", 1, 256),
                    new Arg("originator", Kind.TEXT, false, "--originator", 1, 64),
                    new Arg("timeout", Kind.TEXT, false, "--timeout", 1, 32), flag("readOnly", "--read-only"),
                    new Arg("devices", Kind.TEXTS, false, "--device", 1, 256),
                    new Arg("removeDevices", Kind.TEXTS, false, "--remove-device", 1, 256), DESCRIPTION,
                    new Arg("unset", Kind.TEXTS, false, "--unset", 1, 5), SITE),
            local("site-use", List.of("site", "use"), flag("none", "--none"),
                    new Arg("name", Kind.TEXT, false, null, 1, 64)),
            local("site-remove", List.of("site", "remove"), SITE),
            read("skills", List.of("skills", "list")),
            text("skill-show", List.of("skills", "show"), NAME, new Arg("file", Kind.TEXT, false, null, 1, 256)),
            local("skills-install", List.of("skills", "install"), AGENT, SCOPE, FORCE, DRY, SKILLS),
            local("skills-update", List.of("skills", "update"), AGENT, SCOPE, FORCE, DRY, SKILLS),
            local("skills-remove", List.of("skills", "remove"), AGENT, SCOPE, FORCE, DRY, SKILLS),
            text("completion", List.of("completion"), new Arg("shell", Kind.CHOICE, true, null, 1, 1,
                    List.of("bash", "zsh", "fish", "powershell"))),
            read("describe", List.of("describe")),
            text("reference", List.of("describe", "--output=md"),
                    choice("page", "--page", "commands", "limits")),
            read("version", List.of("version")));

    private Operations() {
    }

    private static Arg flag(String name, String option) {
        return new Arg(name, Kind.FLAG, false, option, 0, 1);
    }

    private static Arg choice(String name, String option, String... values) {
        return new Arg(name, Kind.CHOICE, false, option, 1, 1, List.of(values));
    }

    private static Arg many(String name, String option) {
        return new Arg(name, Kind.TEXTS, false, option, 1, 20);
    }

    private static Arg names() {
        return new Arg("names", Kind.TEXTS, true, null, 1, Limits.MAX_NAMES);
    }

    private static Arg elements() {
        return new Arg("count", Kind.INTEGER, false, "--count", 1, 0xFFFF);
    }

    private static Operation read(String name, List<String> command, Arg... args) {
        return new Operation(name, command, Mode.READ, Output.JSON, true, SHORT, List.of(args));
    }

    private static Operation text(String name, List<String> command, Arg... args) {
        return new Operation(name, command, Mode.READ, Output.TEXT, true, SHORT, List.of(args));
    }

    private static Operation plan(String name, List<String> command, Arg... args) {
        return new Operation(name, command, Mode.PLAN, Output.JSON, true, SHORT, List.of(args));
    }

    private static Operation local(String name, List<String> command, Arg... args) {
        return new Operation(name, command, Mode.LOCAL, Output.JSON, false, SHORT, List.of(args));
    }

    /** The operation with a name, among those that the page plans first or among the others. */
    static Optional<Operation> find(Object name, boolean planned) {
        return ALL.stream().filter(o -> o.name().equals(name) && (o.mode() == Mode.PLAN) == planned).findFirst();
    }

    /**
     * Checks the arguments of a request.
     *
     * @param op the operation
     * @param given the arguments of the request
     * @param files the files of the session
     * @throws IllegalArgumentException when an argument is unknown, missing or not valid; the message names it
     */
    static Call call(Operation op, Object given, Names files) {
        if (given != null && !(given instanceof Map<?, ?>)) {
            throw new IllegalArgumentException("the arguments must be an object");
        }
        Map<?, ?> args = given == null ? Map.of() : (Map<?, ?>) given;
        for (Object k : args.keySet()) {
            if (op.args().stream().noneMatch(a -> a.name().equals(k))) {
                String shown = String.valueOf(k);
                throw new IllegalArgumentException("unknown argument '" + Text.oneLine(shown.length() > 64
                        ? shown.substring(0, 64) + "…" : shown) + "'");
            }
        }
        List<String> options = new ArrayList<>();
        List<String> positionals = new ArrayList<>();
        List<String> read = new ArrayList<>();
        for (Arg a : op.args()) {
            Object v = args.get(a.name());
            if (a.kind() == Kind.FLAG) {
                if (v != null && !(v instanceof Boolean)) {
                    throw new IllegalArgumentException("'" + a.name() + "': give true or false");
                }
                if (Boolean.TRUE.equals(v)) {
                    options.add(a.option());
                }
                continue;
            }
            if (v == null) {
                if (a.required()) {
                    throw new IllegalArgumentException("the argument '" + a.name() + "' is required");
                }
                continue;
            }
            for (String text : a.kind() == Kind.FILE ? List.of(file(a, v, files, read)) : texts(a, v, files)) {
                if (a.option() == null) {
                    positionals.add(text);
                } else {
                    options.add(a.option() + "=" + text);
                }
            }
        }
        return new Call(List.copyOf(options), List.copyOf(positionals), List.copyOf(read));
    }

    /** The device that a call is for, or {@code null} when it names none, or more than one. */
    static String device(Operation op, Call call) {
        int at = 0;
        for (Arg a : op.args()) {
            if (a.name().equals("device")) {
                return at < call.positionals().size() ? call.positionals().get(at) : null;
            }
            if (a.option() == null) {
                at++;
            }
        }
        return null;
    }

    /** The name of a file in the directory of the job. Two files with one name get different ones. */
    private static String file(Arg a, Object v, Names files, List<String> read) {
        if (!(v instanceof String id) || id.length() > 32) {
            throw new IllegalArgumentException("'" + a.name() + "': give a file of this session");
        }
        read.add(id);
        return "in" + read.size() + "/" + files.file(id);
    }

    private static List<String> texts(Arg a, Object v, Names files) {
        return switch (a.kind()) {
            case TEXT -> List.of(text(a, v, a.max()));
            case TEXTS -> {
                if (!(v instanceof List<?> list) || list.size() < a.min() || list.size() > a.max()) {
                    throw new IllegalArgumentException("'" + a.name() + "': give a list of " + a.min() + " to "
                            + a.max() + " items");
                }
                yield list.stream().map(o -> text(a, o, MAX_TEXT)).toList();
            }
            case INTEGER -> {
                if (!(v instanceof Long n) || n < a.min() || n > a.max()) {
                    throw new IllegalArgumentException("'" + a.name() + "': give an integer from " + a.min() + " to "
                            + a.max());
                }
                yield List.of(Long.toString(n));
            }
            case CHOICE -> {
                if (!(v instanceof String s) || !a.choices().contains(s)) {
                    throw new IllegalArgumentException("'" + a.name() + "': give one of "
                            + String.join(", ", a.choices()));
                }
                yield List.of(s);
            }
            case CONFIG -> {
                if (!(v instanceof Long n)) {
                    throw new IllegalArgumentException("'" + a.name() + "': give the number of a configuration");
                }
                yield List.of(files.config(n));
            }
            case FLAG, FILE -> throw new IllegalStateException(a.name());
            case DURATION -> {
                if (!(v instanceof String s) || !DURATION.matcher(s).matches() || Durations.parse(s).filter(
                        d -> d.compareTo(Duration.ofMillis(a.min())) >= 0
                                && d.compareTo(Duration.ofMillis(a.max())) <= 0).isEmpty()) {
                    throw new IllegalArgumentException("'" + a.name() + "': give a duration from "
                            + Durations.format(Duration.ofMillis(a.min())) + " to "
                            + Durations.format(Duration.ofMillis(a.max())) + ", such as 500ms or 3s");
                }
                yield List.of(s);
            }
        };
    }

    private static String text(Arg a, Object v, long max) {
        if (!(v instanceof String s) || s.isEmpty() || s.length() > max
                || !s.chars().allMatch(c -> c >= 0x20 && c != 0x7f)) {
            throw new IllegalArgumentException("'" + a.name() + "': give a text of 1 to " + max
                    + " characters, without control characters");
        }
        return s;
    }

    /** The arguments of the command, with the parameters after {@code --} so that none is read as an option. */
    static List<String> commandLine(Operation op, Call call) {
        List<String> args = new ArrayList<>(op.command());
        String output = switch (op.output()) {
            case JSON, JSON_LINES -> "--output=json";
            case LINES -> "--output=jsonl";
            case TEXT, LOG -> null;
        };
        if (output != null) {
            args.add(output);
        }
        if (op.mode() == Mode.READ) {
            args.add("--read-only");
        }
        args.addAll(call.options());
        if (!call.positionals().isEmpty()) {
            args.add("--");
            args.addAll(call.positionals());
        }
        return args;
    }

    /**
     * The text that the person types before a change with a strong effect: the device, as the request names it.
     *
     * @return the text, or empty when a confirmation is enough
     */
    static Optional<String> typed(Operation op, Call call, List<Change> changes) {
        boolean strong = op.name().equals("probe-write") || changes.stream().anyMatch(
                c -> STRONG.contains(c.service()) || c.service().startsWith("service "));
        return strong ? Optional.of(call.positionals().get(0)) : Optional.empty();
    }

    /** The same command as a person types it in a POSIX shell. */
    static String shown(List<String> globals, Operation op, Call call) {
        List<String> words = new ArrayList<>(List.of("ethip"));
        words.addAll(globals);
        words.addAll(op.command());
        words.addAll(call.options());
        if (call.positionals().stream().anyMatch(p -> p.startsWith("-"))) {
            words.add("--");
        }
        words.addAll(call.positionals());
        // The person has the file in the current directory, not in the one of the job.
        return String.join(" ", words.stream().map(w -> call.files().isEmpty() ? w : COPY.matcher(w).replaceFirst("$1"))
                .map(Operations::quoted).toList());
    }

    private static String quoted(String word) {
        String inQuotes = "'" + word.replace("'", "'\\''") + "'";
        return PLAIN.matcher(word).matches() ? word : inQuotes;
    }
}
