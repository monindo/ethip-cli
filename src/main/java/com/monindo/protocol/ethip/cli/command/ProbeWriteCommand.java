package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.ConnectionClosedException;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.MalformedMessageException;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.Ascii;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Stop;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import com.monindo.protocol.ethip.client.logix.TagInfo;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

/** {@code ethip probe-write}: writes what the user names, checks it, and puts the earlier value back. */
@Command(name = "probe-write", description = "Check the writes of one device and write a report. For a test bench "
        + "only: each value that you name changes for a moment, then the command puts the earlier value back. Choose "
        + "data that moves no equipment. Without a name, it lists tags and writes nothing. --outputs and --reset disturb the "
        + "device, and the command cannot take them back. The report holds the address, the names and the values of the device. The command sends it to nobody.")
public final class ProbeWriteCommand extends DeviceCommand {

    private static final int MAX_TARGETS = 20;
    private static final int CANDIDATES = 50;
    /** A value that changes by itself is under the control of something else. */
    private static final int LOOKS = 5;
    private static final Duration LOOK = Duration.ofMillis(500);
    private static final Duration STOP_LIMIT = Duration.ofSeconds(60);
    /** How often the run reads a target that it must put back. */
    private static final int TRIES = 3;
    private static final int TCP_IP = 0xF5;
    /** Longest text of a value that goes back: the report must hold all of it. */
    private static final int MAX_BEFORE = 20_000;
    private static final String PROGRAM = "Program:";
    /** The CIP Safety objects. */
    private static final Set<Integer> SAFETY = Set.of(0x39, 0x3A, 0x3B, 0x3C, 0x3D, 0x3E, 0x3F, 0x49, 0x4A, 0x4B, 0x58,
            0x59, 0x5A, 0x5B);

    @Option(names = "--tag", paramLabel = "NAME", description = "A tag to write. Can be repeated.")
    private List<String> tags = new ArrayList<>();

    @Option(names = "--pccc", paramLabel = "ADDRESS", description = "A data file address of an SLC 500 or MicroLogix "
            + "to write, for example N7:0. Needs --originator. Can be repeated.")
    private List<String> pccc = new ArrayList<>();

    @Option(names = "--plc5", paramLabel = "ADDRESS", description = "A data file address of a PLC-5 to write. Needs "
            + "--originator. Can be repeated.")
    private List<String> plc5 = new ArrayList<>();

    @Option(names = "--attribute", paramLabel = "PATH", description = "An attribute, class/instance/attribute. The "
            + "command writes the octets that it has now: the value does not change. Can be repeated.")
    private List<String> attributes = new ArrayList<>();

    @Option(names = "--file", paramLabel = "FILE", description = "The file of the report. Default: "
            + "probe-write-<date>-<id>.json in the working directory.")
    private Path file;

    @Mixin
    private ProbeActions actions = new ProbeActions();

    private final List<Map<String, Object>> targets = new ArrayList<>();
    private final List<Map<String, Object>> notRestored = new ArrayList<>();
    /** Targets that hold something that the run does not know: no other write goes there. */
    private final Set<String> lost = new HashSet<>();
    /** Targets that a request of this run can have changed. */
    private final Set<String> written = new HashSet<>();
    /** Targets whose value is not sure before one more read: a write had no answer, or the value moved after it. */
    private final Set<String> unsure = new HashSet<>();
    private boolean audited = true;
    /** Whether something answered, and the last request without an answer. */
    private boolean answered;
    private EthipException silent;

    /** Something that the run reads at the end, and its row in the report. */
    private record Row(String target, Supplier<ProbeTarget.State> read, ProbeTarget.State before,
            Map<String, Object> line) {
    }

    /** Makes the command. */
    public ProbeWriteCommand(Context context) {
        super(context, "probe-write");
    }

    @Override
    public Integer call() {
        format();
        if (context.host().agent()) {
            throw new CliException(ExitCode.REFUSED, "refused: an AI agent cannot run probe-write. Nothing was sent.");
        }
        List<DataRef.Tag> tagRefs = tags.stream().map(ProbeCommand::tag).toList();
        List<DataRef.Pccc> slc = pccc.stream().map(ProbeWriteCommand::address).toList();
        List<DataRef.Pccc> plc = plc5.stream().map(ProbeWriteCommand::address).toList();
        List<DataRef.Attribute> paths = attributes.stream().map(ProbeWriteCommand::attribute).toList();
        int count = tagRefs.size() + slc.size() + plc.size() + paths.size();
        if (count > MAX_TARGETS) {
            throw new CliException(ExitCode.USAGE, "at most " + MAX_TARGETS + " names");
        }
        actions.check(context);
        Device device = device();
        if (count == 0 && !actions.any()) {
            return candidates(device);
        }
        SafetyGate gate = new SafetyGate(context, "probe-write");
        gate.checkAllowed();
        if (!slc.isEmpty() || !plc.isEmpty()) {
            context.session().requireOriginator("PCCC");
        }
        try (ProbeRun run = new ProbeRun(context, "probe-write", device);
                Stop stop = new Stop(context, STOP_LIMIT, "stopping: putting the earlier values back")) {
            run.check("identity", "the identity of the device", facts -> {
                run.identity(answer(() -> Identities.read(client(), device)));
                return ProbeRun.pass(run.identity().productName());
            });
            List<ProbeTarget.Plan> plans = new ArrayList<>();
            tagRefs.forEach(t -> plan(run, stop, plans, t.toString(), () -> ProbeTarget.tag(logix(device), t)));
            slc.forEach(a -> plan(run, stop, plans, a.toString(),
                    () -> ProbeTarget.pccc(client().pccc(device.target()), a.address(), false)));
            plc.forEach(a -> plan(run, stop, plans, a.toString(),
                    () -> ProbeTarget.pccc(client().pccc(device.target()), a.address(), true)));
            paths.forEach(a -> plan(run, stop, plans, a.toString(),
                    () -> ProbeTarget.attribute(client(), device, a)));
            if (silent != null && !answered) {
                throw silent;
            }
            watch(run, stop, plans);
            return write(run, stop, gate, device, plans);
        }
    }

    private static DataRef.Pccc address(String text) {
        DataRef.Pccc p = ProbeCommand.address(text);
        if (p.address().bit().isPresent()) {
            throw new CliException(ExitCode.USAGE, "a single bit cannot be written: name the word");
        }
        return p;
    }

    private static DataRef.Attribute attribute(String text) {
        DataRef.Attribute a = DataRef.path(text);
        if (a.attribute().isEmpty()) {
            throw new CliException(ExitCode.USAGE, "--attribute is class/instance/attribute");
        }
        if (a.classId() == TCP_IP) {
            throw new CliException(ExitCode.REFUSED, "refused: a write to the TCP/IP Interface object can cut the "
                    + "device from the network. Nothing was sent.");
        }
        if (SAFETY.contains(a.classId())) {
            throw new CliException(ExitCode.REFUSED, "refused: this is a safety object. Nothing was sent.");
        }
        return a;
    }

    // ---- without a name

    private int candidates(Device device) {
        List<TagInfo> all;
        try {
            all = await(logix(device).listTags());
        } catch (EthipException e) {
            context.diagnostic("the device gives no tag list: " + ProbeRun.reason(e) + ". Name the data with --tag, "
                    + "--pccc, --plc5 or --attribute.");
            throw e;
        }
        List<TagInfo> simple = all.stream().filter(i -> i.type().isPresent() && i.dimensions() == 0
                && ProbeTags.valid(i)).toList();
        Table table = new Table("TAG", "TYPE", "VALUE");
        List<Object> found = new ArrayList<>();
        for (TagInfo i : simple.subList(0, Math.min(CANDIDATES, simple.size()))) {
            try {
                TagValue v = await(logix(device).readTag(new TagName(i.name()), 1));
                table.row(i.name(), i.type().orElseThrow(), Values.plain(v));
                found.add(map("name", i.name(), "type", i.type().orElseThrow().name(), "value", Values.json(v)));
            } catch (EthipException e) {
                context.trace("no candidate: " + Text.oneLine(i.name()) + ": " + ProbeRun.reason(e));
            }
        }
        emit(map("device", device.toString(), "candidates", found, "more", Math.max(0, simple.size() - CANDIDATES)),
                table::render);
        context.note("The program of the controller can use any of these tags. No write was sent.");
        context.note("Choose tags that move no equipment, then run: ethip probe-write DEVICE --tag NAME --dry-run");
        return ExitCode.SUCCESS.code();
    }

    // ---- plan

    /** Reads a target and adds its plan, unless it cannot be read or something else changes it. */
    private void plan(ProbeRun run, Stop stop, List<ProbeTarget.Plan> plans, String name,
            Supplier<ProbeTarget.Plan> read) {
        if (stop.requested()) {
            run.notRun(name, "the run was stopped");
            return;
        }
        boolean program = name.regionMatches(true, 0, PROGRAM, 0, PROGRAM.length());
        if (name.indexOf(':', program ? PROGRAM.length() : 0) >= 0 && !DataRef.PCCC.matcher(name).matches()) {
            run.notRun(name, "refused: a tag of a module");
            return;
        }
        if (plans.stream().anyMatch(p -> Ascii.equalsIgnoreCase(p.target(), name))) {
            run.notRun(name, "it is named twice");
            return;
        }
        run.check("before " + name, "a value that can be read", facts -> {
            ProbeTarget.Plan plan = answer(read);
            facts.put("value", ProbeRun.text(String.valueOf(plan.now().json())));
            if (before(plan.now()).length() >= MAX_BEFORE) {
                run.notRun("write " + name, "the value is too large for the report");
                return ProbeRun.pass("");
            }
            plans.add(plan);
            plan.skipped().forEach(s -> run.notRun(s[0], s[1]));
            return ProbeRun.pass("");
        });
    }

    /** A read of the plan; it notes whether the device answers at all. */
    private <T> T answer(Supplier<T> read) {
        try {
            T value = reconnect(read);
            answered = true;
            return value;
        } catch (EthipException e) {
            if (ProbeRun.isLost(e)) {
                silent = e;
            } else {
                answered = true;
            }
            throw e;
        }
    }

    /** The complete value that a restore needs, for the report. */
    private static String before(ProbeTarget.State state) {
        return ProbeRun.text(String.valueOf(state.json()), MAX_BEFORE);
    }

    /** Reads all targets several times, and removes those that something else changes. */
    private static void watch(ProbeRun run, Stop stop, List<ProbeTarget.Plan> plans) {
        if (plans.isEmpty()) {
            return;
        }
        run.check("stable-values", "each value stays the same for 2 seconds", facts -> {
            List<String> moving = new ArrayList<>();
            for (int i = 1; i < LOOKS && !stop.pause(LOOK); i++) {
                plans.removeIf(p -> {
                    String why;
                    try {
                        why = reconnect(() -> read(p.read())).same(p.now()) ? null
                                : "the value changes: something else controls it";
                    } catch (EthipException e) {
                        why = "the value cannot be read again: " + ProbeRun.reason(e);
                    }
                    if (why != null) {
                        moving.add(ProbeRun.text(p.target()));
                        run.notRun("write " + p.target(), why);
                    }
                    return why != null;
                });
            }
            facts.put("moving", moving);
            return ProbeRun.pass(moving.isEmpty() ? "" : moving.size() + " targets left out");
        });
    }

    private int write(ProbeRun run, Stop stop, SafetyGate gate, Device device, List<ProbeTarget.Plan> plans) {
        List<Change> all = new ArrayList<>();
        for (ProbeTarget.Plan p : plans) {
            for (ProbeTarget.Way w : p.ways()) {
                all.add(change(device, w));
                all.add(restore(device, w));
            }
        }
        all.addAll(actions.changes(device));
        if (all.isEmpty()) {
            context.diagnostic("no write is possible.");
        }
        if (context.options().dryRun()) {
            gate.apply(all, c -> {
                throw new IllegalStateException("a dry run sends nothing");
            });
            context.note("dry run: no write was sent, and there is no report.");
            emit(map("file", null, "report", document(run)), run::table);
            return code(run);
        }
        if (!all.isEmpty()) {
            for (int i = 0; i < all.size(); i++) {
                context.diagnostic("plan " + (i + 1) + ": " + SafetyGate.describe(all.get(i)));
            }
            actions.warn(context);
            gate.confirm(all);
        }
        stop.hold();
        List<Row> rows = rows(plans);
        Path out = run.file(file);
        // Before the first write: after a kill, this file has the values to put back.
        ProbeRun.write(out, document(run));
        for (ProbeTarget.Plan p : plans) {
            for (ProbeTarget.Way w : p.ways()) {
                String name = w.name() + " " + w.target();
                if (stop.requested()) {
                    run.notRun(name, "the run was stopped");
                } else if (!audited) {
                    run.notRun(name, "the audit trail cannot be written");
                } else if (lost.contains(w.target())) {
                    run.notRun(name, "the target does not hold its earlier value");
                } else {
                    run.check(name, w.refusal() ? "a refusal: the type is wrong" : "the value moves, then goes back",
                            facts -> way(gate, device, w, facts));
                }
            }
        }
        last(rows);
        if (!actions.run(run, stop, gate, client(), device, context, audited && notRestored.isEmpty())) {
            audited = false;
        }
        return finish(run, out);
    }

    /** One row for each target, and one more for each write that changes more of it than the first read shows. */
    private List<Row> rows(List<ProbeTarget.Plan> plans) {
        List<Row> rows = new ArrayList<>();
        for (ProbeTarget.Plan p : plans) {
            rows.add(row(p.target(), p.read(), p.now()));
            p.ways().stream().filter(w -> w.before().parts().size() != p.now().parts().size())
                    .forEach(w -> rows.add(row(w.target(), w.read(), w.before())));
        }
        rows.forEach(r -> targets.add(r.line()));
        return rows;
    }

    private static Row row(String target, Supplier<ProbeTarget.State> read, ProbeTarget.State before) {
        return new Row(target, read, before, map("target", ProbeRun.text(target), "before", before(before), "after",
                null));
    }

    /**
     * Reads the targets once more: a device can take a write after its answer was given up. A device that does not
     * answer is asked once only, so that the report comes before the end of a stopped process. The largest value of a
     * target comes first: its row has all that must go back.
     */
    private void last(List<Row> rows) {
        EthipException gone = null;
        for (Row r : rows.reversed()) {
            String why = null;
            try {
                if (gone != null) {
                    throw gone;
                }
                ProbeTarget.State now = reconnect(() -> read(r.read()));
                r.line().put("after", ProbeRun.text(String.valueOf(now.json())));
                if (!now.same(r.before()) && written.contains(r.target())) {
                    why = "the device holds another value at the end of the checks";
                }
            } catch (EthipException e) {
                context.trace("no value at the end: " + ProbeRun.reason(e));
                gone = ProbeRun.isLost(e) ? e : gone;
                if (unsure.contains(r.target())) {
                    why = "the value at the end of the checks cannot be read: " + ProbeRun.reason(e);
                }
            }
            if (why != null && notRestored.stream().noneMatch(
                    n -> n.get("target").equals(ProbeRun.text(r.target())))) {
                lose(r.target(), r.before(), why);
            }
        }
    }

    private static Change change(Device device, ProbeTarget.Way w) {
        return new Change(device.toString(), w.service(), w.target(), w.before().json(), w.sent());
    }

    private static Change restore(Device device, ProbeTarget.Way w) {
        return new Change(device.toString(), w.service(), w.target(), w.test().json(), w.before().json());
    }

    // ---- write and restore

    /** One write, the read that proves it, and the restore, which runs whatever happened before. */
    private ProbeRun.Result way(SafetyGate gate, Device device, ProbeTarget.Way w, Map<String, Object> facts) {
        facts.put("before", ProbeRun.text(String.valueOf(w.before().json())));
        facts.put("sent", ProbeRun.text(String.valueOf(w.sent())));
        ProbeTarget.State now;
        try {
            now = reconnect(() -> read(w.read()));
        } catch (EthipException e) {
            return ProbeRun.verdict(e);
        }
        if (!now.same(w.before())) {
            lost.add(w.target());
            if (written.contains(w.target())) {
                unsure.add(w.target());
            }
            return ProbeRun.fail("the value changed since the plan. Not written");
        }
        ProbeRun.Result result = null;
        EthipException refused = null;
        try {
            gate.send(change(device, w), c -> {
                written.add(w.target());
                try {
                    known(w.write());
                } catch (EthipException e) {
                    late(w, e);
                    throw e;
                }
            });
        } catch (EthipException e) {
            refused = e;
        } catch (CliException e) {
            // The request can be sent already: the restore below still runs.
            context.diagnostic("warning: " + e.getMessage());
            audited = false;
            result = ProbeRun.fail("the audit trail cannot be written");
        } finally {
            ProbeRun.Result proof = settle(gate, device, w, refused, facts);
            result = result == null || lost.contains(w.target()) ? proof : result;
        }
        return result;
    }

    /** Notes a write that the device can still take: it had no answer, and it can move the value. */
    private void late(ProbeTarget.Way w, EthipException e) {
        if (ProbeRun.isLost(e) && (w.refusal() || !w.test().same(w.before()))) {
            unsure.add(w.target());
        }
    }

    /** Reads what the device holds after the write, gives the verdict, and puts the earlier value back. */
    private ProbeRun.Result settle(SafetyGate gate, Device device, ProbeTarget.Way w, EthipException refused,
            Map<String, Object> facts) {
        ProbeTarget.State now;
        try {
            now = look(w);
        } catch (EthipException e) {
            if (!w.refusal()) {
                return lose(w.target(), w.before(), "the value after the write cannot be read: " + ProbeRun.reason(e));
            }
            // A value of a wrong type can make the tag unreadable: only this run can have written it.
            facts.put("after", ProbeRun.reason(e));
            return back(gate, device, w, ProbeRun.fail("the tag cannot be read after a write of a wrong type: "
                    + ProbeRun.reason(e)), facts);
        }
        facts.put("after", ProbeRun.text(String.valueOf(now.json())));
        ProbeRun.Result verdict = verdict(w, refused, now);
        if (now.same(w.before())) {
            return verdict;
        }
        if (!now.madeOf(w.before(), w.test()) && !w.refusal()) {
            return lose(w.target(), w.before(),
                    "the device holds a value that the run did not write: it was left as it is");
        }
        return back(gate, device, w, verdict, facts);
    }

    /** Puts the earlier value back, and proves it with a read. */
    private ProbeRun.Result back(SafetyGate gate, Device device, ProbeTarget.Way w, ProbeRun.Result verdict,
            Map<String, Object> facts) {
        try {
            if (!gate.restore(restore(device, w), c -> known(w.restore()))) {
                audited = false;
            }
        } catch (EthipException e) {
            // The next read tells whether the device took the request.
            facts.put("restore", ProbeRun.reason(e));
        }
        try {
            ProbeTarget.State end = look(w);
            facts.put("restored", ProbeRun.text(String.valueOf(end.json())));
            return end.same(w.before()) ? verdict : lose(w.target(), w.before(), "the restore did not take effect");
        } catch (EthipException e) {
            return lose(w.target(), w.before(), "the value after the restore cannot be read: " + ProbeRun.reason(e));
        }
    }

    /** Reads the target; a lost answer or a lost connection does not end the restore at the first try. */
    private ProbeTarget.State look(ProbeTarget.Way w) {
        for (int i = 1; i < TRIES; i++) {
            try {
                return read(w.read());
            } catch (EthipException e) {
                context.trace("read again: " + ProbeRun.reason(e));
            }
        }
        return read(w.read());
    }

    /** A read, and a second one when the device closes the connection: some do it after a request that they refuse. */
    private static <T> T reconnect(Supplier<T> read) {
        try {
            return read.get();
        } catch (ConnectionClosedException e) {
            return read.get();
        }
    }

    /** One request of a write. */
    private static void known(Runnable request) {
        read(() -> {
            request.run();
            return null;
        });
    }

    /** One read. An answer that the library cannot use is a failure like the others: it never ends the run. */
    private static ProbeTarget.State read(Supplier<ProbeTarget.State> read) {
        try {
            return read.get();
        } catch (IllegalArgumentException | IllegalStateException | CompletionException e) {
            throw new MalformedMessageException(ProbeRun.unexpected(e));
        }
    }

    private static ProbeRun.Result verdict(ProbeTarget.Way w, EthipException refused, ProbeTarget.State now) {
        if (w.refusal()) {
            if (refused == null) {
                return ProbeRun.fail("the device accepts a wrong type");
            }
            return refused instanceof com.monindo.protocol.ethip.CipException ? ProbeRun.pass(ProbeRun.reason(refused))
                    : ProbeRun.verdict(refused);
        }
        boolean moved = !w.test().same(w.before());
        if (refused != null) {
            ProbeRun.Result r = ProbeRun.verdict(refused);
            return moved && now.same(w.test()) ? new ProbeRun.Result(r.outcome(), r.detail()
                    + ", but the device took the value") : r;
        }
        return now.same(w.test()) ? ProbeRun.pass(moved ? "" : "the same octets")
                : ProbeRun.fail("the device accepts the write and holds another value");
    }

    private ProbeRun.Result lose(String target, ProbeTarget.State before, String why) {
        lost.add(target);
        notRestored.add(map("target", ProbeRun.text(target), "before", before(before), "reason",
                ProbeRun.text(why)));
        return ProbeRun.fail(why);
    }

    // ---- report

    private Map<String, Object> document(ProbeRun run) {
        return run.document("ethip-probe-write/1", map("targets", targets, "notRestored", notRestored));
    }

    private int finish(ProbeRun run, Path out) {
        Map<String, Object> report = document(run);
        CliException failure = null;
        try {
            ProbeRun.write(out, report);
        } catch (CliException e) {
            // The values to put back are more important than the report: they come first.
            failure = e;
        }
        emit(map("file", failure == null ? out.toString() : null, "report", report), run::table);
        for (Map<String, Object> n : notRestored) {
            context.diagnostic("NOT RESTORED: " + n.get("target") + ", value before " + n.get("before") + ": "
                    + n.get("reason"));
        }
        if (failure != null) {
            if (notRestored.isEmpty()) {
                throw failure;
            }
            context.diagnostic(failure.getMessage());
            return ExitCode.PARTIAL.code();
        }
        run.end(out, "The report was not sent.");
        return code(run);
    }

    /** A value that is not back is worse than an audit trail that misses a line. */
    private int code(ProbeRun run) {
        if (notRestored.isEmpty() && !audited) {
            return ExitCode.INTERNAL.code();
        }
        return !notRestored.isEmpty() || run.has(ProbeRun.FAIL) || run.has(ProbeRun.NO_ANSWER)
                ? ExitCode.PARTIAL.code() : ExitCode.SUCCESS.code();
    }
}
