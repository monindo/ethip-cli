package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.util.Map;
import picocli.CommandLine.Command;

/** {@code ethip identify}: the identity of one device. */
@Command(name = "identify", description = "Show the identity of a device: vendor, type, product code, revision, "
        + "serial number and name.")
public final class IdentifyCommand extends DeviceCommand {

    /** Makes the command. */
    public IdentifyCommand(Context context) {
        super(context, "identify");
    }

    @Override
    public Integer call() {
        format();
        Device device = device();
        DeviceIdentity identity = Identities.read(client(), device);
        Map<String, Object> m = Identities.json(identity);
        Table table = new Table("FIELD", "VALUE");
        m.forEach(table::row);
        Map<String, Object> doc = map("device", device.toString());
        doc.putAll(m);
        emitTable(doc, table);
        return ExitCode.SUCCESS.code();
    }
}
