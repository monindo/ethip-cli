package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.AuditLog;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import com.monindo.protocol.ethip.client.EthipClient;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip undo}: write back the values that one session of the audit trail replaced. */
@Command(name = "undo", description = "Write back what a session changed: by default the last one. A value that "
        + "changed since is left as it is, and listed.")
public final class UndoCommand extends BaseCommand {

    private static final List<String> SERVICES = List.of("write", "set-attribute", "set-assembly");

    @Option(names = "--session", paramLabel = "ID", description = "The session, as 'ethip audit log' shows it. "
            + "Default: the last session that changed something and is not an undo.")
    private String session;

    /** Makes the command. */
    public UndoCommand(Context context) {
        super(context, "undo");
    }

    @Override
    public String schema() {
        return "ethip-cli/undo/2";
    }

    /** One thing that the session changed: a tag, a PCCC address, an attribute or an assembly of a device. */
    private record Target(String device, String service, String name) {
    }

    /** What the device holds now, how to read a value of the trail in the same form, and how to write it back. */
    private record Access(Object current, UnaryOperator<Object> form, Consumer<Object> write) {
    }

    @Override
    public Integer call() {
        format();
        SafetyGate gate = new SafetyGate(context, "undo");
        gate.checkAllowed();
        List<Map<String, Object>> lines = lines();
        String chosen = String.valueOf(lines.get(0).get("session"));
        String site = context.session().profile().map(p -> p.name()).orElse(null);
        Object made = lines.get(0).get("site");
        if (!Objects.equals(site, made)) {
            throw new CliException(ExitCode.REFUSED, made == null
                    ? "the changes were made without a site profile: run undo without one. Nothing was sent."
                    : "the changes were made with the site profile " + Text.oneLine(String.valueOf(made))
                            + ": give the same --site. Nothing was sent.");
        }
        List<Object> skipped = new ArrayList<>();
        Map<Target, List<Map<String, Object>>> targets = new LinkedHashMap<>();
        for (int i = lines.size() - 1; i >= 0; i--) {
            Map<String, Object> l = lines.get(i);
            if (!"ok".equals(l.get("result"))) {
                skip(skipped, l, "the request failed");
            } else if (!SERVICES.contains(l.get("service"))) {
                skip(skipped, l, "this change cannot be written back");
            } else {
                targets.computeIfAbsent(new Target(String.valueOf(l.get("device")), String.valueOf(l.get("service")),
                        String.valueOf(l.get("target"))), k -> new ArrayList<>()).add(l);
            }
        }
        List<Change> plan = new ArrayList<>();
        Map<Change, Runnable> sends = new IdentityHashMap<>();
        targets.forEach((target, changes) -> plan(target, changes, skipped).ifPresent(p -> {
            plan.add(p.getKey());
            sends.put(p.getKey(), p.getValue());
        }));
        if (plan.isEmpty()) {
            context.diagnostic("nothing to write back. Nothing was sent.");
        }
        new WriteBack(plan).apply(gate, c -> sends.get(c).run(), w -> result(chosen, plan, skipped, w));
        return skipped.isEmpty() ? ExitCode.SUCCESS.code() : ExitCode.PARTIAL.code();
    }

    private void result(String chosen, List<Change> plan, List<?> skipped, WriteBack done) {
        Table table = new Table("DEVICE", "NAME", "BEFORE", "VALUE", "SENT");
        plan.forEach(c -> table.row(c.device(), c.target(), c.before(), c.value(), done.sent(c)));
        emitTable(map("session", chosen, "sent", done.sent(), "changes", plan.stream().map(c -> map("device",
                c.device(), "name", c.target(), "before", c.before(), "value", c.value())).toList(), "skipped",
                skipped, "notRestored", done.notRestored()), table);
    }

    /** The lines of the session to undo, oldest first. */
    private List<Map<String, Object>> lines() {
        List<Map<String, Object>> all = AuditLog.read(context.session().audit().file()).stream()
                .filter(l -> l.get("session") instanceof String && !"serve".equals(l.get("via"))).toList();
        String chosen = null;
        for (Map<String, Object> l : all) {
            String id = String.valueOf(l.get("session"));
            if (session != null) {
                if (!id.startsWith(session) || id.equals(chosen)) {
                    continue;
                }
                if (chosen != null) {
                    throw new CliException(ExitCode.USAGE, "--session: more than one session starts with "
                            + Text.oneLine(session));
                }
                chosen = id;
            } else if ("ok".equals(l.get("result")) && !"undo".equals(l.get("command"))
                    && ("cli".equals(l.get("via")) || "ui".equals(l.get("via")))) {
                chosen = id;
            }
        }
        if (chosen == null || chosen.isEmpty()) {
            throw new CliException(ExitCode.USAGE, session == null ? "the audit trail has no change to undo"
                    : "the audit trail has no session " + Text.oneLine(session));
        }
        String id = chosen;
        return all.stream().filter(l -> id.equals(l.get("session"))).toList();
    }

    private void skip(List<Object> skipped, Map<String, Object> line, String reason) {
        skipped.add(map("time", line.get("time"), "device", line.get("device"), "name", line.get("target"),
                "reason", reason));
        context.diagnostic("skipped: " + Text.oneLine(line.get("service") + " " + line.get("target") + " on "
                + line.get("device") + ": " + reason));
    }

    /**
     * The one write that takes a target back to its value before the session, however many times the session changed
     * it: a value in between never goes to the device again.
     */
    private Optional<Map.Entry<Change, Runnable>> plan(Target target, List<Map<String, Object>> newestFirst,
            List<Object> skipped) {
        Access access;
        try {
            Device device = context.session().device(target.device(), OptionalInt.empty());
            int count = newestFirst.get(0).get("sent") instanceof List<?> l ? l.size() : 1;
            access = target.service().equals("write") ? data(device, target.name(), count)
                    : octets(device, target.service(), target.name());
        } catch (EthipException | CliException | IllegalArgumentException e) {
            newestFirst.forEach(l -> skip(skipped, l, "the value now cannot be read: " + e.getMessage()));
            return Optional.empty();
        }
        Object state = access.current();
        String reason = null;
        for (Map<String, Object> l : newestFirst) {
            if (reason == null) {
                try {
                    if (!same(state, access.form().apply(l.get("sent")))) {
                        reason = "it holds another value now";
                    } else if (l.get("before") == null) {
                        reason = "the value before was not read";
                    } else {
                        state = access.form().apply(l.get("before"));
                    }
                } catch (CliException | IllegalArgumentException e) {
                    reason = "the line cannot be read: " + e.getMessage();
                }
            }
            if (reason != null) {
                skip(skipped, l, reason);
            }
        }
        if (same(state, access.current())) {
            return Optional.empty();
        }
        Object back = state;
        return Optional.of(Map.entry(new Change(target.device(), target.service(), target.name(), access.current(),
                back), () -> access.write().accept(back)));
    }

    private static boolean same(Object a, Object b) {
        return DiffCommand.text(a).equals(DiffCommand.text(b));
    }

    private Access data(Device device, String target, int count) {
        DataRef ref = DataRef.parse(target);
        if (ref instanceof DataRef.Pccc) {
            context.session().requireOriginator("PCCC");
        }
        TagValue current = ref instanceof DataRef.Tag t ? await(logix(device).readTag(t.name(), count))
                : await(client().pccc(device.target()).read(((DataRef.Pccc) ref).address(), count));
        CipType type = Values.typeOf(current).orElseThrow(
                () -> new CliException(ExitCode.USAGE, "the CLI does not write structures"));
        return new Access(Values.json(current), o -> Values.json(value(o, type)), o -> {
            if (ref instanceof DataRef.Tag t) {
                await(logix(device).writeTag(t.name(), value(o, type)));
            } else {
                await(client().pccc(device.target()).write(((DataRef.Pccc) ref).address(), value(o, type)));
            }
        });
    }

    private static TagValue value(Object json, CipType type) {
        List<?> list = json instanceof List<?> l ? l : List.of(json);
        List<CipValue> elements = list.stream().map(o -> Values.parse(String.valueOf(o), type)).toList();
        return new TagValue(elements);
    }

    private Access octets(Device device, String service, String target) {
        ClassId cls;
        InstanceId instance;
        AttributeId attribute;
        if (service.equals("set-assembly")) {
            cls = new ClassId(4);
            instance = new InstanceId(Integer.parseInt(target.substring(target.indexOf('/') + 1)));
            attribute = new AttributeId(3);
        } else {
            DataRef.Attribute a = DataRef.path(target);
            cls = new ClassId(a.classId());
            instance = new InstanceId((int) a.instance());
            attribute = new AttributeId(a.attribute().orElseThrow());
        }
        return new Access(await(client().getAttribute(device.target(), cls, instance, attribute)).hex(),
                x -> Values.hex(String.valueOf(x)).hex(), x -> await(client().setAttribute(device.target(), cls,
                        instance, attribute, Values.hex(String.valueOf(x)))));
    }

    private EthipClient client() {
        return context.session().client();
    }

    private LogixClient logix(Device device) {
        return client().logix(device.target());
    }
}
