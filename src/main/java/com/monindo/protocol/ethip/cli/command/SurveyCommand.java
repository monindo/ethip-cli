package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.snapshot.Snapshot;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip survey}: what is on a network. */
@Command(name = "survey", description = "Read the identity, the network settings and the tags of each device of a "
        + "subnet, or of the devices given. It only reads.")
public final class SurveyCommand extends BaseCommand {

    @Parameters(index = "0..*", paramLabel = "DEVICE", description = "The devices. Without them: discovery.")
    private List<String> devices;

    @Option(names = "--snapshots", paramLabel = "DIR", description = "Write one snapshot file for each device into "
            + "this directory.")
    private Path snapshots;

    /** Makes the command. */
    public SurveyCommand(Context context) {
        super(context, "survey");
    }

    @Override
    public Integer call() {
        format();
        List<String> targets = devices != null ? devices
                : await(context.session().client().discover(DiscoverCommand.broadcast(context), Limits.DISCOVER_WAIT))
                        .stream().map(d -> d.source().getAddress().getHostAddress()).distinct().toList();
        Table table = new Table("DEVICE", "PRODUCT", "REVISION", "SERIAL", "TAGS", "ADDRESS SETTING");
        List<Object> list = new ArrayList<>();
        int failed = 0;
        for (int i = 0; i < targets.size(); i++) {
            if (context.stopRequested()) {
                context.note("note: stopped. " + (targets.size() - i) + " devices were not read.");
                break;
            }
            Device device = context.session().device(targets.get(i), OptionalInt.empty());
            try {
                Snapshot s = Snapshots.take(context, device);
                Map<String, Object> network = Networks.read(context.session().client(), device, (name, why) -> { });
                if (snapshots != null) {
                    write(snapshots.resolve("device-" + (i + 1) + ".json"), s);
                }
                Object address = network.get("interface") instanceof Map<?, ?> m ? m.get("address") : null;
                table.row(device, s.identity().get("productName"), s.identity().get("revision"),
                        s.identity().get("serialNumber"), s.tagError() == null ? s.tags().size() : "not read", address);
                list.add(map("device", device.toString(), "identity", s.identity(), "network", network, "tags",
                        s.tagError() == null ? s.tags().size() : null, "tagError", s.tagError(), "error", null));
            } catch (EthipException e) {
                failed++;
                table.row(device, "no answer: " + e.getMessage(), null, null, null, null);
                list.add(map("device", device.toString(), "identity", null, "network", null, "tags", null,
                        "tagError", null, "error",
                        String.valueOf(e.getMessage())));
            }
            context.progress(device.toString(), null, i + 1, targets.size());
        }
        emitTable(map("devices", list), table);
        return outcome(list.size() - failed, failed);
    }

    private void write(Path file, Snapshot snapshot) {
        Path target = context.host().directory().resolve(file);
        try {
            Path parent = target.toAbsolutePath().getParent();
            if (parent != null) {
                SecureFiles.directories(parent);
            }
            SecureFiles.write(target, snapshot.toJson());
        } catch (IOException e) {
            throw new CliException(ExitCode.INTERNAL, "cannot write " + file + ": " + SecureFiles.reason(e));
        }
    }
}
