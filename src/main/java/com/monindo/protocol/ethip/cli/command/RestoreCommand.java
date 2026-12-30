package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.Ascii;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import com.monindo.protocol.ethip.cli.snapshot.Snapshot;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * {@code ethip restore}: writes the values of a snapshot back, for the tags that the user names only. A snapshot also
 * holds counters and values of the process, so there is no way to write all of it.
 */
@Command(name = "restore", description = "Write values of a snapshot back to the device that it was taken from: only "
        + "the tags that you name, and only those with another value now. It asks for confirmation.")
public final class RestoreCommand extends DeviceCommand {

    private static final List<String> SAME = List.of("vendorId", "deviceType", "productCode", "serialNumber");

    @Parameters(index = "1", paramLabel = "SNAPSHOT", description = "The snapshot file.")
    private Path file;

    @Parameters(index = "2..*", arity = "1..*", paramLabel = "NAME", description = "The tags to write back, at most "
            + Limits.MAX_NAMES + ".")
    private List<String> names;

    @Option(names = "--other-device", description = "Also write to a device with another identity, for example after "
            + "the replacement of a controller.")
    private boolean other;

    /** Makes the command. */
    public RestoreCommand(Context context) {
        super(context, "restore");
    }

    @Override
    public Integer call() {
        format();
        SafetyGate gate = new SafetyGate(context, "restore");
        gate.checkAllowed();
        if (names.size() > Limits.MAX_NAMES) {
            throw new CliException(ExitCode.USAGE, "at most " + Limits.MAX_NAMES + " names");
        }
        Snapshot snapshot = Snapshot.read(context.host().directory().resolve(file));
        // All names are checked before the first request: a wrong name never leaves a half of the work.
        Map<String, Snapshot.Tag> wanted = wanted(snapshot);
        Device device = device();
        sameDevice(snapshot, device);
        LogixClient logix = logix(device);
        List<Change> plan = new ArrayList<>();
        Map<Change, TagValue> values = new IdentityHashMap<>();
        List<String> equal = new ArrayList<>();
        for (Snapshot.Tag t : wanted.values()) {
            TagValue current = await(logix.readTag(tagName(t), 1));
            CipType type = Values.typeOf(current).orElse(null);
            if (type == null || !type.name().equals(t.type())) {
                throw new CliException(ExitCode.REFUSED, Text.oneLine(t.name()) + " is " + t.type()
                        + " in the snapshot, and has another type in the device. Nothing was sent.");
            }
            TagValue value = new TagValue(List.of(Values.parse(String.valueOf(t.value()), type)));
            if (DiffCommand.text(Values.json(current)).equals(DiffCommand.text(Values.json(value)))) {
                equal.add(t.name());
            } else {
                Change c = new Change(device.toString(), "write", t.name(), Values.json(current), Values.json(value));
                plan.add(c);
                values.put(c, value);
            }
        }
        if (plan.isEmpty()) {
            context.diagnostic("each value is the one of the snapshot. Nothing was sent.");
        }
        new WriteBack(plan).apply(gate, c -> await(logix.writeTag(new TagName(c.target()), values.get(c))), done -> {
            Table table = new Table("NAME", "BEFORE", "VALUE", "SENT");
            plan.forEach(c -> table.row(c.target(), c.before(), c.value(), done.sent(c)));
            emitTable(map("device", device.toString(), "snapshot", snapshot.time(), "sent", done.sent(), "changes",
                    plan.stream().map(c -> map("name", c.target(), "before", c.before(), "value", c.value())).toList(),
                    "equal", equal, "notRestored", done.notRestored()), table);
        });
        return ExitCode.SUCCESS.code();
    }

    private Map<String, Snapshot.Tag> wanted(Snapshot snapshot) {
        Map<String, Snapshot.Tag> all = new LinkedHashMap<>();
        snapshot.tags().forEach(t -> all.put(Ascii.lower(t.name()), t));
        Map<String, Snapshot.Tag> wanted = new LinkedHashMap<>();
        for (String name : names) {
            Snapshot.Tag t = all.get(Ascii.lower(name));
            if (t == null) {
                throw new CliException(ExitCode.USAGE, "the snapshot has no tag " + Text.oneLine(name));
            }
            if (t.value() == null || t.value() instanceof Map<?, ?> || t.value() instanceof List<?>) {
                throw new CliException(ExitCode.USAGE, Text.oneLine(name) + " is a structure, or the snapshot has no "
                        + "value for it: such a tag cannot be written back");
            }
            tagName(t);
            wanted.put(Ascii.lower(name), t);
        }
        return wanted;
    }

    private static TagName tagName(Snapshot.Tag t) {
        try {
            return new TagName(t.name());
        } catch (IllegalArgumentException e) {
            throw new CliException(ExitCode.USAGE, "the snapshot has a tag name that is not valid: "
                    + Text.oneLine(t.name()));
        }
    }

    /** Two devices can have the same tags, and the same address at two sites. */
    private void sameDevice(Snapshot snapshot, Device device) {
        Map<String, Object> now = Identities.json(Identities.read(client(), device));
        List<String> differ = SAME.stream().filter(k -> !DiffCommand.text(snapshot.identity().get(k))
                .equals(DiffCommand.text(now.get(k)))).toList();
        if (!differ.isEmpty()) {
            String what = "the snapshot is from another device: " + String.join(", ", differ) + " differ";
            if (!other) {
                throw new CliException(ExitCode.REFUSED, what + ". Nothing was sent. If this is what you want, add "
                        + "--other-device");
            }
            context.note("warning: " + what);
        }
    }
}
