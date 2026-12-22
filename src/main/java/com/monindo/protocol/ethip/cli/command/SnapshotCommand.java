package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.snapshot.Snapshot;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip snapshot}: the identity and the tag values of a device. */
@Command(name = "snapshot", description = "Save the identity and the tag values of a device. It only reads. Arrays "
        + "a structure has the values of its members. Arrays are listed without values.")
public final class SnapshotCommand extends DeviceCommand {

    @Option(names = "--file", paramLabel = "FILE", description = "The JSON file to write. Without it: standard "
            + "output.")
    private Path file;

    /** Makes the command. */
    public SnapshotCommand(Context context) {
        super(context, "snapshot");
    }

    @Override
    public Integer call() {
        format();
        Snapshot snapshot = Snapshots.take(context, device());
        if (file == null) {
            Table table = new Table("NAME", "TYPE", "VALUE");
            snapshot.tags().forEach(t -> table.row(t.name(), t.type(), t.value()));
            Map<String, Object> doc = snapshot.toMap();
            doc.remove("schema");
            emitTable(doc, table);
            return ExitCode.SUCCESS.code();
        }
        try {
            SecureFiles.write(context.host().directory().resolve(file), snapshot.toJson());
        } catch (IOException e) {
            throw new CliException(ExitCode.INTERNAL, "cannot write " + file + ": " + SecureFiles.reason(e));
        }
        boolean read = snapshot.tagError() == null;
        emitTable(map("file", file.toString(), "tags", read ? snapshot.tags().size() : null, "tagError",
                snapshot.tagError()), new Table("FILE", "TAGS").row(file, read ? snapshot.tags().size() : "not read"));
        return ExitCode.SUCCESS.code();
    }
}
