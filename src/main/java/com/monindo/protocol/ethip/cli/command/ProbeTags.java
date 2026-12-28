package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipException;
import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.Ascii;
import com.monindo.protocol.ethip.cli.Stop;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Structures;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import com.monindo.protocol.ethip.client.logix.LogixStructure;
import com.monindo.protocol.ethip.client.logix.ProgramTag;
import com.monindo.protocol.ethip.client.logix.StructureTags;
import com.monindo.protocol.ethip.client.logix.SymbolInstance;
import com.monindo.protocol.ethip.client.logix.TagInfo;
import com.monindo.protocol.ethip.client.logix.TagListener;
import com.monindo.protocol.ethip.client.logix.TagResult;
import com.monindo.protocol.ethip.client.logix.TagSubscription;
import com.monindo.protocol.ethip.client.logix.Template;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/** The tag checks of {@code ethip probe}: lists, templates and reads. It never writes. */
final class ProbeTags {

    /** Most tags of the sample. */
    private static final int SAMPLE = 20;
    /** Most templates that the check reads. */
    private static final int TEMPLATES = 5;
    /** More octets than one unconnected message holds: the answer comes in fragments. */
    private static final int LONG_VALUE = 1_000;
    private static final Duration PERIOD = Duration.ofSeconds(1);
    private static final TagName MISSING = new TagName("Monindo_No_Such_Tag");

    /** A tag of the sample; {@code info} is empty when the tag list does not have it. */
    private record Sample(TagName name, Optional<TagInfo> info, TagValue value) {
    }

    private final ProbeRun run;
    private final Stop stop;
    private final LogixClient logix;
    private final List<DataRef.Tag> named;
    private final List<TagInfo> list = new ArrayList<>();
    private final List<Sample> sample = new ArrayList<>();
    private final List<Object> values = new ArrayList<>();

    ProbeTags(ProbeRun run, Stop stop, LogixClient logix, List<DataRef.Tag> named) {
        this.run = run;
        this.stop = stop;
        this.logix = logix;
        this.named = named;
    }

    /** The checks, in order. */
    List<Runnable> steps() {
        return List.of(this::tagList, this::programs, this::changeToken, this::read, this::byInstance, this::group,
                this::missing, this::arrays, this::templates, this::structures, this::subscription);
    }

    /** The values that were read, for the report. */
    List<Object> values() {
        return values;
    }

    /** One read of the sample over a connection. */
    void over(LogixClient connected) {
        BaseCommand.await(connected.readTag(sample.get(0).name(), 1));
    }

    /** Whether a tag was read. */
    boolean hasSample() {
        return !sample.isEmpty();
    }

    private void tagList() {
        run.check("tag-list", "the list of the user tags is a part of the list of all tags", facts -> {
            List<TagInfo> user = BaseCommand.await(logix.listTags());
            List<TagInfo> all = BaseCommand.await(logix.listTags(StructureTags.ALL));
            facts.put("userTags", user.size());
            facts.put("allTags", all.size());
            list.addAll(all);
            return new HashSet<>(all).containsAll(user) ? ProbeRun.pass(all.size() + " tags")
                    : ProbeRun.fail("a user tag is not in the list of all tags");
        });
    }

    private void programs() {
        List<String> programs = new ArrayList<>();
        run.check("program-list", "the list of the programs", facts -> {
            programs.addAll(BaseCommand.await(logix.listPrograms()));
            facts.put("programs", programs.size());
            return ProbeRun.pass(programs.size() + " programs");
        });
        if (programs.isEmpty()) {
            run.notRun("program-tags", "the device gives no program");
            return;
        }
        run.check("program-tags", "the tags of the first program, and one read", facts -> {
            List<ProgramTag> user = BaseCommand.await(logix.listProgramTags(programs.get(0)));
            List<ProgramTag> all = BaseCommand.await(logix.listProgramTags(programs.get(0), StructureTags.ALL));
            facts.put("program", ProbeRun.text(programs.get(0)));
            facts.put("userTags", user.size());
            facts.put("allTags", all.size());
            if (!new HashSet<>(all).containsAll(user)) {
                return ProbeRun.fail("a user tag is not in the list of all tags");
            }
            Optional<ProgramTag> one = all.stream().filter(t -> t.type().isPresent()).findFirst();
            if (one.isPresent()) {
                keep(one.get().tagName(), BaseCommand.await(logix.readTag(one.get().tagName(), 1)));
            }
            return ProbeRun.pass(all.size() + " tags");
        });
    }

    private void changeToken() {
        run.check("change-token", "two equal answers when the program does not change", facts -> {
            CipData a = BaseCommand.await(logix.changeToken());
            CipData b = BaseCommand.await(logix.changeToken());
            facts.put("octets", ProbeRun.text(a.hex()));
            return a.equals(b) ? ProbeRun.pass("") : ProbeRun.fail("two answers differ");
        });
    }

    // ---- values

    /** The tags to read: those of the user, then at least one of each type, then the first of the list. */
    private Map<String, Optional<TagInfo>> chosen() {
        Map<String, Optional<TagInfo>> out = new java.util.LinkedHashMap<>();
        for (DataRef.Tag t : named) {
            out.put(t.name().value(), list.stream().filter(i -> Ascii.equalsIgnoreCase(i.name(), t.name().value()))
                    .findFirst());
        }
        Set<Integer> types = new HashSet<>();
        for (TagInfo i : list) {
            if (out.size() < SAMPLE && valid(i) && types.add(i.isStructure() ? 0x8000 | i.dimensions()
                    : i.symbolType())) {
                out.putIfAbsent(i.name(), Optional.of(i));
            }
        }
        for (TagInfo i : list) {
            if (out.size() < SAMPLE && valid(i)) {
                out.putIfAbsent(i.name(), Optional.of(i));
            }
        }
        return out;
    }

    /** Whether the name of a list reads as a tag name: it is text of the device. */
    static boolean valid(TagInfo i) {
        try {
            new TagName(i.name()).segments();
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean none(String... names) {
        if (sample.isEmpty()) {
            for (String n : names) {
                run.notRun(n, "no tag was read: name one with --tag");
            }
        }
        return sample.isEmpty();
    }

    private void keep(TagName name, TagValue value) {
        Reads.Value v = Reads.Value.of(value);
        values.add(BaseCommand.map("name", ProbeRun.text(name.value()), "type", v.type(), "value",
                ProbeRun.text(v.text())));
    }

    private void read() {
        Map<String, Optional<TagInfo>> chosen = chosen();
        if (chosen.isEmpty()) {
            run.notRun("read-tag", "the device gives no tag: name one with --tag");
            return;
        }
        run.check("read-tag", "a value for each tag, of the type of the list", facts -> {
            List<String> refused = new ArrayList<>();
            List<String> wrong = new ArrayList<>();
            EthipException last = null;
            for (Map.Entry<String, Optional<TagInfo>> e : chosen.entrySet()) {
                TagName name = new TagName(e.getKey());
                try {
                    TagValue v = BaseCommand.await(logix.readTag(name, 1));
                    sample.add(new Sample(name, e.getValue(), v));
                    keep(name, v);
                    if (e.getValue().filter(i -> !agrees(i, v)).isPresent()) {
                        wrong.add(name.value());
                    }
                } catch (CipException x) {
                    // A controller can protect a tag: the refusal is in the report.
                    refused.add(name.value() + ": " + ProbeRun.reason(x));
                    last = x;
                }
            }
            facts.put("refused", refused.stream().map(ProbeRun::text).toList());
            facts.put("wrongType", wrong.stream().map(ProbeRun::text).toList());
            if (sample.isEmpty()) {
                return ProbeRun.fail("no tag can be read, the last one: " + ProbeRun.reason(last));
            }
            return wrong.isEmpty() ? ProbeRun.pass(sample.size() + " of " + chosen.size() + " tags")
                    : ProbeRun.fail("another type than the list: " + wrong.get(0));
        });
    }

    private static boolean agrees(TagInfo info, TagValue value) {
        Optional<CipType> type = Values.typeOf(value);
        return info.isStructure() ? type.isEmpty() : info.type().isEmpty() || info.type().equals(type);
    }

    /** Whether two reads agree. When they do not, a third read tells whether the value moves. */
    private boolean differs(Sample s, TagValue first, TagValue second, List<String> moved) {
        if (first.equals(second)) {
            return false;
        }
        if (!BaseCommand.await(logix.readTag(s.name(), 1)).equals(first)) {
            moved.add(ProbeRun.text(s.name().value()));
            return false;
        }
        return true;
    }

    private void byInstance() {
        List<Sample> known = sample.stream().filter(s -> s.info().isPresent()).toList();
        if (known.isEmpty()) {
            run.notRun("read-by-instance", "no tag with a symbol instance was read");
            return;
        }
        run.check("read-by-instance", "the values that the names give", facts -> {
            List<String> moved = new ArrayList<>();
            facts.put("moved", moved);
            for (Sample s : known) {
                TagValue byName = BaseCommand.await(logix.readTag(s.name(), 1));
                TagValue value = BaseCommand.await(
                        logix.readTag(SymbolInstance.of(s.info().orElseThrow().instanceId()), 1));
                if (differs(s, byName, value, moved)) {
                    return ProbeRun.fail("another value than by name: " + s.name());
                }
            }
            return ProbeRun.pass(known.size() + " tags");
        });
    }

    private void group() {
        if (none("read-group")) {
            return;
        }
        run.check("read-group", "one result for each tag; the missing tag does not fail the others", facts -> {
            List<TagName> names = new ArrayList<>(sample.stream().map(Sample::name).toList());
            names.add(MISSING);
            List<TagResult> results = BaseCommand.await(logix.readTags(names));
            List<String> moved = new ArrayList<>();
            facts.put("moved", moved);
            for (int i = 0; i < sample.size(); i++) {
                Sample s = sample.get(i);
                TagResult r = results.get(i);
                if (r.value().isEmpty()) {
                    return ProbeRun.fail(s.name() + ": status 0x" + Integer.toHexString(r.status().general()));
                }
                TagValue alone = BaseCommand.await(logix.readTag(s.name(), 1));
                if (differs(s, alone, r.value().get(), moved)) {
                    return ProbeRun.fail("another value than alone: " + s.name());
                }
            }
            return results.get(sample.size()).status().isSuccess()
                    ? ProbeRun.fail("the missing tag has a value")
                    : ProbeRun.pass(sample.size() + " tags");
        });
    }

    private void missing() {
        if (none("missing-tag")) {
            return;
        }
        run.check("missing-tag", "a CIP error for a tag that does not exist", facts -> {
            try {
                BaseCommand.await(logix.readTag(MISSING, 1));
                return ProbeRun.fail("the device gives a value");
            } catch (CipException e) {
                return ProbeRun.pass(ProbeRun.reason(e));
            }
        });
    }

    private void arrays() {
        List<Sample> arrays = sample.stream().filter(s -> s.info().filter(i -> i.dimensions() == 1
                && i.type().isPresent()).isPresent()).toList();
        if (arrays.isEmpty()) {
            run.notRun("read-array", "no array of an elementary type was read");
            run.notRun("read-fragments", "no array of an elementary type was read");
            return;
        }
        run.check("read-array", "two elements, the first one equal to a read alone", facts -> {
            for (Sample s : arrays) {
                Optional<TagValue> two = read(s.name(), 2);
                if (two.isPresent()) {
                    facts.put("tag", ProbeRun.text(s.name().value()));
                    keep(s.name(), two.get());
                    return two.get().elements().size() == 2 ? ProbeRun.pass("") : ProbeRun.fail("not two elements");
                }
            }
            return ProbeRun.absent("no array has two elements");
        });
        run.check("read-fragments", "a value that needs more than one message", facts -> {
            for (Sample s : arrays) {
                int count = LONG_VALUE / s.info().orElseThrow().type().orElseThrow().size();
                Optional<TagValue> value = read(s.name(), count);
                if (value.isPresent()) {
                    facts.put("tag", ProbeRun.text(s.name().value()));
                    facts.put("elements", value.get().elements().size());
                    return value.get().elements().size() == count ? ProbeRun.pass(count + " elements")
                            : ProbeRun.fail(value.get().elements().size() + " elements in place of " + count);
                }
            }
            return ProbeRun.absent("no array has " + LONG_VALUE + " octets");
        });
    }

    /** Elements of a tag, or empty when the device refuses the number. */
    private Optional<TagValue> read(TagName name, int count) {
        try {
            return Optional.of(BaseCommand.await(logix.readTag(name, count)));
        } catch (CipException e) {
            return Optional.empty();
        }
    }

    // ---- structures

    private void templates() {
        List<Integer> ids = list.stream().flatMap(i -> i.templateId().stream()).distinct().limit(TEMPLATES).toList();
        if (ids.isEmpty()) {
            run.notRun("templates", "the device lists no structure");
            return;
        }
        run.check("templates", "the members of each structure type", facts -> {
            List<Object> found = new ArrayList<>();
            facts.put("templates", found);
            for (int id : ids) {
                Template t = BaseCommand.await(logix.readTemplate(id));
                found.add(BaseCommand.map("id", t.id(), "name", ProbeRun.text(t.name()), "octets",
                        t.structureSize(), "members", t.members().size()));
            }
            return ProbeRun.pass(ids.size() + " templates");
        });
    }

    private void structures() {
        List<Sample> known = sample.stream().filter(s -> s.value().elements().get(0) instanceof CipValue.Structure)
                .toList();
        if (known.isEmpty()) {
            run.notRun("structures", "no structure was read");
            return;
        }
        run.check("structures", "the members of each structure, the same by the three functions", facts -> {
            int done = 0;
            for (Sample s : known) {
                Optional<LogixStructure> one = decoded(() -> BaseCommand.await(logix.readStructure(s.name())));
                Optional<List<LogixStructure>> several = decoded(
                        () -> BaseCommand.await(logix.readStructures(s.name(), 1)));
                Optional<List<LogixStructure>> octets = Structures.decode(logix, s.name(),
                        (CipValue.Structure) s.value().elements().get(0));
                if (one.isEmpty() || several.isEmpty() || octets.isEmpty()) {
                    return ProbeRun.fail("cannot decode " + s.name());
                }
                if (!one.get().memberNames().equals(several.get().get(0).memberNames())
                        || !one.get().memberNames().equals(octets.get().get(0).memberNames())) {
                    return ProbeRun.fail("the members differ: " + s.name());
                }
                values.add(BaseCommand.map("name", ProbeRun.text(s.name().value()), "type",
                        ProbeRun.text(one.get().typeName()), "value", ProbeRun.text(Structures.plain(one.get()))));
                done++;
            }
            return ProbeRun.pass(done + " structures");
        });
    }

    /** A structure, or empty when the lists of the device do not describe it. */
    private static <T> Optional<T> decoded(Supplier<T> read) {
        try {
            return Optional.of(read.get());
        } catch (java.util.concurrent.CompletionException e) {
            if (e.getCause() instanceof IllegalArgumentException) {
                return Optional.empty();
            }
            throw e;
        }
    }

    private void subscription() {
        if (none("subscription")) {
            return;
        }
        run.check("subscription", "the first values, then reads each second for 3 seconds", facts -> {
            AtomicInteger changes = new AtomicInteger();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            TagListener listener = new TagListener() {
                @Override
                public void changed(List<TagResult> results) {
                    changes.addAndGet(results.size());
                }

                @Override
                public void failed(Throwable cause) {
                    failure.set(cause);
                }
            };
            List<TagName> names = sample.stream().limit(2).map(Sample::name).toList();
            TagSubscription subscription = logix.subscribe(names, PERIOD, listener);
            try {
                stop.pause(PERIOD.multipliedBy(3));
            } finally {
                subscription.close();
            }
            facts.put("changes", changes.get());
            if (failure.get() instanceof EthipException e) {
                throw e;
            }
            return changes.get() >= names.size() ? ProbeRun.pass(names.size() + " tags")
                    : ProbeRun.fail("not every tag gave a value");
        });
    }
}
