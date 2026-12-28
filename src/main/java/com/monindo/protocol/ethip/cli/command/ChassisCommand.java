package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip chassis}: the identity of the module in each slot behind a communication module. */
@Command(name = "chassis", description = "Read the identity of the module in each slot of a chassis, through its "
        + "communication module.")
public final class ChassisCommand extends BaseCommand {

    @Parameters(index = "0", paramLabel = "DEVICE", description = "The communication module: host[:port] or an alias.")
    private String spec;

    @Option(names = "--slots", paramLabel = "N", defaultValue = "17", description = "The number of slots to try, from "
            + "slot 0.")
    private int slots;

    /** Makes the command. */
    public ChassisCommand(Context context) {
        super(context, "chassis");
    }

    @Override
    public Integer call() {
        format();
        if (slots < 1 || slots > Limits.MAX_SLOT + 1) {
            throw new CliException(ExitCode.USAGE, "--slots is 1 to " + (Limits.MAX_SLOT + 1));
        }
        Table table = new Table("SLOT", "PRODUCT", "VENDOR", "TYPE", "REVISION", "SERIAL");
        List<Object> found = new ArrayList<>();
        for (int slot = 0; slot < slots && !context.stopRequested(); slot++) {
            Device device = context.session().device(spec, OptionalInt.of(slot));
            try {
                DeviceIdentity i = Identities.read(context.session().client(), device);
                table.row(slot, i.productName(), i.vendorId(), i.deviceType(),
                        i.revisionMajor() + "." + i.revisionMinor(), i.serialNumber());
                Map<String, Object> m = map("slot", slot);
                m.putAll(Identities.json(i));
                found.add(m);
            } catch (EthipException e) {
                // An empty slot answers with an error: it is not a failure of the command.
                context.trace("slot " + slot + ": " + e.getMessage());
            }
            context.progress("slot " + slot, null, slot + 1, slots);
        }
        emitTable(map("modules", found), table);
        if (found.isEmpty()) {
            context.note("note: no slot answered. A device without a backplane has no slots.");
            return ExitCode.NO_ANSWER.code();
        }
        return ExitCode.SUCCESS.code();
    }
}
