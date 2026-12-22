package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.ClassId;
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
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import picocli.CommandLine.Command;

/** {@code ethip undo}: write back the value that the last change replaced. */
@Command(name = "undo", description = "Write back the value that the last change of the audit trail replaced, when "
        + "the device still holds the value sent. Each run goes one change further back.")
public final class UndoCommand extends BaseCommand {

    private static final List<String> SERVICES = List.of("write", "set-attribute", "set-assembly");

    /** Makes the command. */
    public UndoCommand(Context context) {
        super(context, "undo");
    }

    @Override
    public Integer call() {
        format();
        SafetyGate gate = new SafetyGate(context, "undo");
        gate.checkAllowed();
        Map<String, Object> last = last(AuditLog.read(context.session().audit().file()));
        String site = context.session().profile().map(p -> p.name()).orElse(null);
        if (!Objects.equals(site, last.get("site"))) {
            throw new CliException(ExitCode.REFUSED, "the change was made with the site profile "
                    + Text.oneLine(String.valueOf(last.get("site"))) + ": give the same --site. Nothing was sent.");
        }
        Device device = context.session().device(String.valueOf(last.get("device")), OptionalInt.empty());
        String service = String.valueOf(last.get("service"));
        String target = String.valueOf(last.get("target"));
        Object before = last.get("before");
        Object sent = last.get("sent");
        Plan plan = service.equals("write") ? data(device, target, before, sent)
                : octets(device, service, target, String.valueOf(before), String.valueOf(sent));
        Change change = new Change(device.toString(), service, target, plan.current(), before);
        boolean done = gate.apply(List.of(change), c -> plan.send().run());
        emitTable(map("device", device.toString(), "name", target, "before", plan.current(), "value", before,
                "sent", done), new Table("NAME", "BEFORE", "VALUE", "SENT").row(target, plan.current(), before,
                        done ? "yes" : "no (dry run)"));
        return ExitCode.SUCCESS.code();
    }

    /** What the device holds now, and how to write the earlier value back. */
    private record Plan(Object current, Runnable send) {
    }

    /** The change to undo: an undo line takes the newest change of the same target off the pile. */
    private static Map<String, Object> last(List<Map<String, Object>> lines) {
        Deque<Map<String, Object>> pile = new ArrayDeque<>();
        for (Map<String, Object> l : lines) {
            boolean ours = "cli".equals(l.get("via")) || "ui".equals(l.get("via"));
            if (!ours || !"ok".equals(l.get("result")) || !SERVICES.contains(l.get("service"))) {
                continue;
            }
            if ("undo".equals(l.get("command"))) {
                for (Iterator<Map<String, Object>> i = pile.iterator(); i.hasNext();) {
                    Map<String, Object> e = i.next();
                    if (Objects.equals(e.get("device"), l.get("device"))
                            && Objects.equals(e.get("target"), l.get("target"))) {
                        i.remove();
                        break;
                    }
                }
            } else {
                pile.push(l);
            }
        }
        Map<String, Object> top = pile.peek();
        if (top == null) {
            throw new CliException(ExitCode.USAGE, "the audit trail has no change to undo");
        }
        if (top.get("before") == null) {
            throw new CliException(ExitCode.REFUSED, "the value before the last change of "
                    + Text.oneLine(String.valueOf(top.get("target"))) + " was not read. Nothing was sent.");
        }
        return top;
    }

    private Plan data(Device device, String target, Object before, Object sent) {
        DataRef ref = DataRef.parse(target);
        int count = sent instanceof List<?> l ? l.size() : 1;
        if (ref instanceof DataRef.Pccc) {
            context.session().requireOriginator("PCCC");
        }
        TagValue current = ref instanceof DataRef.Tag t ? await(logix(device).readTag(t.name(), count))
                : await(client().pccc(device.target()).read(((DataRef.Pccc) ref).address(), count));
        CipType type = Values.typeOf(current).orElseThrow(
                () -> new CliException(ExitCode.USAGE, "the CLI does not write structures"));
        Object now = Values.json(current);
        same(target, DiffCommand.text(now), DiffCommand.text(Values.json(value(sent, type))));
        TagValue back = value(before, type);
        return new Plan(now, () -> {
            if (ref instanceof DataRef.Tag t) {
                await(logix(device).writeTag(t.name(), back));
            } else {
                await(client().pccc(device.target()).write(((DataRef.Pccc) ref).address(), back));
            }
        });
    }

    private static TagValue value(Object json, CipType type) {
        List<?> list = json instanceof List<?> l ? l : List.of(json);
        List<CipValue> elements = list.stream().map(o -> Values.parse(String.valueOf(o), type)).toList();
        return new TagValue(elements);
    }

    private Plan octets(Device device, String service, String target, String before, String sent) {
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
        String current = await(client().getAttribute(device.target(), cls, instance, attribute)).hex();
        same(target, current, sent);
        CipData back = Values.hex(before);
        return new Plan(current, () -> await(client().setAttribute(device.target(), cls, instance, attribute, back)));
    }

    private static void same(String target, String current, String sent) {
        if (!current.equals(sent)) {
            throw new CliException(ExitCode.REFUSED, Text.oneLine(target) + " holds " + Text.oneLine(current)
                    + ", not the value sent " + Text.oneLine(sent) + ": something changed it since. Nothing was sent.");
        }
    }

    private EthipClient client() {
        return context.session().client();
    }

    private LogixClient logix(Device device) {
        return client().logix(device.target());
    }
}
