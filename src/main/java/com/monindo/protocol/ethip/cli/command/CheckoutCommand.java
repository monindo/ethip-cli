package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipException;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.MalformedMessageException;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Stop;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.config.Yaml;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip checkout}: run the checks of a commissioning plan. */
@Command(name = "checkout", description = "Run the steps of a checkout plan: read and compare, or write, check and "
        + "write the earlier value back.")
public final class CheckoutCommand extends BaseCommand {

    private static final int MAX_STEPS = 500;
    private static final Duration LONGEST_WAIT = Duration.ofSeconds(60);
    private static final Duration LOOK = Duration.ofMillis(100);

    @Parameters(index = "0", paramLabel = "PLAN", description = "The plan file, YAML.")
    private Path file;

    @Option(names = "--report", paramLabel = "FILE", description = "Also write a Markdown report.")
    private Path report;

    @Option(names = "--junit", paramLabel = "FILE", description = "Write a JUnit XML report to this file.")
    private Path junit;

    /** Makes the command. */
    public CheckoutCommand(Context context) {
        super(context, "checkout");
    }

    /** A value that a tag must have. */
    private record Expect(String tag, Optional<String> equals, Optional<Double> min, Optional<Double> max,
            Duration within) {
    }

    /** One step: a check, after a write when {@code write} is there. */
    private record Step(String name, Device device, Optional<String> write, Optional<String> value, boolean restore,
            Optional<Expect> expect) {
    }

    /**
     * What a step gave.
     *
     * @param step the name of the step
     * @param passed whether the value was the expected one
     * @param error whether the step stopped on an error, so that it checked nothing
     * @param detail what was read, or the error
     * @param seconds how long the step took
     */
    record Outcome(String step, boolean passed, boolean error, String detail, double seconds) {

        Outcome(String step, boolean passed, String detail) {
            this(step, passed, false, detail, 0);
        }

        Outcome after(double time) {
            return new Outcome(step, passed, error, detail, time);
        }
    }

    /** The values that a step wrote and did not put back. */
    private final List<Object> notRestored = new ArrayList<>();
    /** The failure of the audit trail that ends the plan, or {@code null}. */
    private CliException broken;

    @Override
    public Integer call() {
        format();
        List<Step> steps = plan();
        boolean writes = steps.stream().anyMatch(s -> s.write().isPresent());
        SafetyGate gate = new SafetyGate(context, "checkout");
        if (writes) {
            gate.checkAllowed();
        }
        boolean dry = writes && context.options().dryRun();
        List<Change> changes = steps.stream().filter(s -> s.write().isPresent())
                .flatMap(s -> changes(s, !dry).stream()).toList();
        List<Outcome> outcomes = new ArrayList<>();
        if (dry) {
            gate.apply(changes, c -> { });
        } else {
            // All the writes are confirmed once, before the first step.
            if (writes) {
                gate.confirm(changes);
            }
            try (Stop stop = new Stop(context, LONGEST_WAIT, "stopping: writing the earlier value back")) {
                stop.hold();
                for (Step s : steps) {
                    long begin = System.nanoTime();
                    Outcome o = stop.requested() || broken != null ? new Outcome(s.name(), false, true, "not run: "
                            + (broken == null ? "stopped" : "the audit trail cannot be written"), 0)
                            : run(gate, stop, s).after((System.nanoTime() - begin) / 1e9);
                    outcomes.add(o);
                    context.progress(o.step(), o.passed() ? "pass" : "FAIL", outcomes.size(), steps.size());
                }
            }
        }
        long failed = outcomes.stream().filter(o -> !o.passed()).count();
        Table table = new Table("STEP", "RESULT", "DETAIL");
        outcomes.forEach(o -> table.row(o.step(), o.passed() ? "pass" : "FAIL", o.detail()));
        for (Object n : notRestored) {
            Map<?, ?> v = (Map<?, ?>) n;
            context.diagnostic("NOT PUT BACK: " + Text.oneLine(v.get("target") + " on " + v.get("device") + ", value "
                    + v.get("before") + ": " + v.get("reason")));
        }
        if (report != null && !dry) {
            report(outcomes, failed);
        }
        if (junit != null && !dry) {
            write(junit, JunitReport.of("checkout " + file.getFileName(), context.host().clock().instant(),
                    outcomes));
        }
        emitTable(map("plan", file.toString(), "passed", outcomes.size() - failed, "failed", failed, "steps",
                outcomes.stream().map(o -> map("step", o.step(), "passed", o.passed(), "detail", o.detail()))
                        .toList(), "notRestored", notRestored), table);
        if (broken != null) {
            throw broken;
        }
        return failed == 0 ? ExitCode.SUCCESS.code() : ExitCode.PARTIAL.code();
    }

    /** The write of a step and the write that takes it back, with the value now when the device gives it. */
    private List<Change> changes(Step s, boolean read) {
        Object before = null;
        Object value = s.value().orElseThrow();
        if (read) {
            try {
                TagName tag = new TagName(s.write().orElseThrow());
                var logix = context.session().client().logix(s.device().target());
                TagValue now = exchange(() -> await(logix.readTag(tag, 1)));
                var type = Values.typeOf(now);
                if (type.isPresent()) {
                    before = Values.json(now);
                    value = Values.json(TagValue.of(Values.parse(s.value().get(), type.get())));
                }
            } catch (EthipException e) {
                // The step reports it.
                context.trace("no value before for " + s.name() + ": " + e.getMessage());
            }
        }
        Change there = new Change(s.device().toString(), "write", s.write().orElseThrow(), before, value);
        return before == null || !s.restore() ? List.of(there)
                : List.of(there, new Change(there.device(), "write", there.target(), value, before));
    }

    private Outcome run(SafetyGate gate, Stop stop, Step s) {
        try {
            if (s.write().isEmpty()) {
                return check(stop, s, s.expect().orElseThrow());
            }
            TagName tag = new TagName(s.write().get());
            var logix = context.session().client().logix(s.device().target());
            TagValue before = exchange(() -> await(logix.readTag(tag, 1)));
            var type = Values.typeOf(before).orElseThrow(
                    () -> new CliException(ExitCode.USAGE, s.name() + ": structures are not written"));
            TagValue value = TagValue.of(Values.parse(s.value().orElseThrow(), type));
            // The person confirmed the whole plan; each write has its own audit line.
            boolean[] sent = new boolean[1];
            try {
                gate.send(new Change(s.device().toString(), "write", tag.value(), Values.json(before),
                        Values.json(value)), c -> {
                            exchange(() -> await(logix.writeTag(tag, value)));
                            sent[0] = true;
                        });
            } catch (CliException e) {
                if (!sent[0]) {
                    throw e;
                }
                // The write is in the device and its audit line is not in the trail: the value goes back first.
                broken = e;
            } catch (EthipException e) {
                // A refusal changes nothing. Without an answer, the device can hold the new value.
                if (s.restore() && !(e instanceof CipException)) {
                    lost(s, before, "the write has no answer, so the device can hold the new value");
                }
                throw e;
            }
            try {
                return s.expect().isPresent() ? check(stop, s, s.expect().get())
                        : new Outcome(s.name(), true, "written " + s.value().get());
            } finally {
                if (s.restore()) {
                    putBack(gate, s, new Change(s.device().toString(), "write", tag.value(), Values.json(value),
                            Values.json(before)), () -> exchange(() -> await(logix.writeTag(tag, before))),
                            before);
                }
            }
        } catch (EthipException e) {
            return new Outcome(s.name(), false, true, String.valueOf(e.getMessage()), 0);
        }
    }

    /** The value before goes back also when the audit trail cannot be written: the plan ends after it. */
    private void putBack(SafetyGate gate, Step s, Change change, Runnable write, TagValue before) {
        try {
            if (!gate.restore(change, c -> write.run()) && broken == null) {
                broken = new CliException(ExitCode.INTERNAL, "the audit trail cannot be written: the plan stopped");
            }
        } catch (EthipException e) {
            lost(s, before, String.valueOf(e.getMessage()));
            throw e;
        }
    }

    /**
     * One request to the device. An answer that the library cannot use is a failure like the others: it fails its
     * step, the value of the step goes back or is named, and the plan goes on.
     */
    static <T> T exchange(Supplier<T> request) {
        try {
            return request.get();
        } catch (IllegalArgumentException | IllegalStateException | CompletionException e) {
            throw new MalformedMessageException(ProbeRun.unexpected(e));
        }
    }

    private void lost(Step s, TagValue before, String reason) {
        notRestored.add(map("device", s.device().toString(), "target", s.write().orElseThrow(), "before",
                Values.json(before), "reason", reason));
    }

    private Outcome check(Stop stop, Step s, Expect e) {
        var logix = context.session().client().logix(s.device().target());
        TagName tag = new TagName(e.tag());
        long end = System.nanoTime() + e.within().toNanos();
        while (true) {
            TagValue value = exchange(() -> await(logix.readTag(tag, 1)));
            String shown = Values.plain(value);
            if (matches(value, e)) {
                return new Outcome(s.name(), true, e.tag() + " is " + shown);
            }
            if (System.nanoTime() >= end) {
                return new Outcome(s.name(), false, e.tag() + " is " + shown);
            }
            if (stop.pause(LOOK)) {
                return new Outcome(s.name(), false, true, "stopped; " + e.tag() + " is " + shown, 0);
            }
        }
    }

    private static boolean matches(TagValue value, Expect e) {
        if (e.equals().isPresent()) {
            var type = Values.typeOf(value);
            return type.isPresent() && DiffCommand.text(Values.json(value)).equals(DiffCommand.text(
                    Values.json(Values.parse(e.equals().get(), type.get()))));
        }
        double d;
        try {
            d = Double.parseDouble(Values.plain(value));
        } catch (NumberFormatException x) {
            return false;
        }
        return d >= e.min().orElse(-Double.MAX_VALUE) && d <= e.max().orElse(Double.MAX_VALUE);
    }

    private void report(List<Outcome> outcomes, long failed) {
        StringBuilder sb = new StringBuilder("# Checkout ").append(file.getFileName()).append("\n\n")
                .append(context.host().clock().instant()).append(": ").append(outcomes.size() - failed)
                .append(" passed, ").append(failed).append(" failed.\n\n| Step | Result | Detail |\n|---|---|---|\n");
        outcomes.forEach(o -> sb.append("| ").append(cell(o.step())).append(" | ")
                .append(o.passed() ? "pass" : "FAIL").append(" | ").append(cell(o.detail())).append(" |\n"));
        write(report, sb.toString());
    }

    private void write(Path target, String text) {
        try {
            SecureFiles.write(context.host().directory().resolve(target), text);
        } catch (IOException e) {
            throw new CliException(ExitCode.INTERNAL, "cannot write " + target + ": " + SecureFiles.reason(e));
        }
    }

    private static String cell(String text) {
        return Text.oneLine(text).replace("|", "\\|");
    }

    private List<Step> plan() {
        Path path = context.host().directory().resolve(file);
        String text;
        try {
            text = SecureFiles.read(path, Limits.MAX_CONFIG_BYTES);
        } catch (IOException e) {
            throw new CliException(ExitCode.USAGE, file + ": " + SecureFiles.reason(e));
        }
        Yaml.YamlMap m = Yaml.readMap(text, file.toString());
        List<Step> steps = new ArrayList<>();
        for (Yaml.YamlValue v : m.list("steps")) {
            steps.add(step(v.map(), steps.size() + 1));
        }
        m.noOtherKeys();
        if (steps.isEmpty() || steps.size() > MAX_STEPS) {
            throw m.error("give 1 to " + MAX_STEPS + " steps");
        }
        return steps;
    }

    private Step step(Yaml.YamlMap m, int number) {
        String name = m.text("name").orElse("step " + number);
        Device device = context.session().device(m.text("device").orElseThrow(
                () -> m.error("'device' is missing")), OptionalInt.empty());
        Optional<String> write = m.text("write");
        Optional<String> value = m.text("value");
        boolean restore = m.bool("restore").orElse(true);
        Optional<String> read = m.text("read");
        Optional<Expect> expect = m.map("expect").map(e -> expect(e, e.text("tag").orElseThrow(
                () -> e.error("'tag' is missing"))));
        if (read.isPresent()) {
            if (write.isPresent() || expect.isPresent()) {
                throw m.error("a step has 'read', or 'write'");
            }
            expect = Optional.of(expect(m, read.get()));
        } else {
            m.noOtherKeys();
            if (write.isEmpty() || value.isEmpty()) {
                throw m.error("a step has 'read', or 'write' with 'value'");
            }
        }
        tag(m, write.isPresent() ? write.get() : expect.orElseThrow().tag());
        return new Step(name, device, write, value, restore, expect);
    }

    private static void tag(Yaml.YamlMap m, String name) {
        try {
            new TagName(name).segments();
        } catch (IllegalArgumentException e) {
            throw m.error("not a tag name: " + name);
        }
    }

    private static Expect expect(Yaml.YamlMap m, String tag) {
        Optional<String> equals = m.text("equals");
        Optional<Double> min = number(m, "min");
        Optional<Double> max = number(m, "max");
        Duration within = m.text("within").map(t -> Durations.parse(t).filter(d -> d.compareTo(LONGEST_WAIT) <= 0)
                .orElseThrow(() -> m.error("'within' is a duration up to 60s"))).orElse(Duration.ZERO);
        m.noOtherKeys();
        if (equals.isPresent() == (min.isPresent() || max.isPresent())) {
            throw m.error("give 'equals', or 'min' and 'max'");
        }
        tag(m, tag);
        return new Expect(tag, equals, min, max, within);
    }

    private static Optional<Double> number(Yaml.YamlMap m, String key) {
        return m.text(key).map(t -> {
            try {
                return Double.parseDouble(t);
            } catch (NumberFormatException e) {
                throw m.error("'" + key + "' is a number");
            }
        });
    }
}
