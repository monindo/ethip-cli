package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.Ascii;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.snapshot.Snapshot;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip diff}: what differs between two snapshots, or between a snapshot and a device. */
@Command(name = "diff", description = "Compare two snapshots, or a snapshot with a device.")
public final class DiffCommand extends BaseCommand {

    @Parameters(index = "0", paramLabel = "SNAPSHOT", description = "The first snapshot file.")
    private Path first;

    @Parameters(index = "1", paramLabel = "OTHER", description = "The second file, or a device with --live.")
    private String second;

    @Option(names = "--live", description = "The second argument is a device.")
    private boolean live;

    @Option(names = "--slot", paramLabel = "N", description = "With --live: the slot of the controller.")
    private Integer slot;

    /** Makes the command. */
    public DiffCommand(Context context) {
        super(context, "diff");
    }

    @Override
    public Integer call() {
        format();
        Snapshot a = Snapshot.read(context.host().directory().resolve(first));
        Snapshot b = live ? Snapshots.take(context, context.session().device(second,
                slot == null ? OptionalInt.empty() : OptionalInt.of(slot)))
                : Snapshot.read(context.host().directory().resolve(second));
        Table table = new Table("CHANGE", "NAME", "BEFORE", "AFTER");
        List<Object> changes = new ArrayList<>();
        a.identity().forEach((key, value) -> {
            Object other = b.identity().get(key);
            // The status word changes while a device runs: it is not a difference of configuration.
            if (!key.equals("status") && !text(value).equals(text(other))) {
                add(table, changes, "identity", key, value, other);
            }
        });
        // Without the tags of one side, every tag of the other side would look removed or added.
        boolean compared = a.tagError() == null && b.tagError() == null;
        if (!compared) {
            context.note("note: the tags are not compared: " + (a.tagError() != null ? "the first snapshot has none: "
                    + a.tagError() : "the second has none: " + b.tagError()));
        }
        Map<String, Snapshot.Tag> after = compared ? index(b) : Map.of();
        Map<String, Snapshot.Tag> before = compared ? index(a) : Map.of();
        before.forEach((name, t) -> {
            Snapshot.Tag u = after.get(name);
            if (u == null) {
                add(table, changes, "removed", t.name(), t.type(), null);
            } else if (!t.type().equals(u.type()) || t.count() != u.count()) {
                add(table, changes, "type", t.name(), t.type(), u.type());
            } else if (!text(t.value()).equals(text(u.value()))) {
                add(table, changes, "value", t.name(), t.value(), u.value());
            }
        });
        after.forEach((name, u) -> {
            if (!before.containsKey(name)) {
                add(table, changes, "added", u.name(), null, u.type());
            }
        });
        emitTable(map("changes", changes, "tagsCompared", compared), table);
        return ExitCode.SUCCESS.code();
    }

    /** A value in one canonical form, so that a number from a file equals a number from a device. */
    static String text(Object value) {
        if (value instanceof Number n) {
            return new BigDecimal(n.toString()).stripTrailingZeros().toPlainString();
        }
        return value instanceof List<?> l ? l.stream().map(DiffCommand::text).toList().toString()
                : Json.write(value, false);
    }

    private static Map<String, Snapshot.Tag> index(Snapshot s) {
        Map<String, Snapshot.Tag> m = new LinkedHashMap<>();
        s.tags().forEach(t -> m.put(Ascii.lower(t.name()), t));
        return m;
    }

    private static void add(Table table, List<Object> changes, String change, String name, Object before,
            Object after) {
        table.row(change, name, before, after);
        changes.add(map("change", change, "name", name, "before", before, "after", after));
    }
}
