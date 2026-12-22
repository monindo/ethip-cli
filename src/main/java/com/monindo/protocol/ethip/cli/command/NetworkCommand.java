package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.util.Map;
import picocli.CommandLine.Command;

/** {@code ethip network}: the TCP/IP Interface and Ethernet Link objects. */
@Command(name = "network", description = "Show the network settings of a device, from its TCP/IP Interface and "
        + "Ethernet Link objects.")
public final class NetworkCommand extends DeviceCommand {

    /** Makes the command. */
    public NetworkCommand(Context context) {
        super(context, "network");
    }

    @Override
    public Integer call() {
        format();
        Device device = device();
        int[] failed = {0};
        Map<String, Object> values = Networks.read(client(), device, (name, why) -> {
            failed[0]++;
            context.note("note: " + name + ": " + why);
        });
        Table table = new Table("FIELD", "VALUE");
        values.forEach(table::row);
        emitTable(map("device", device.toString(), "network", values), table);
        return outcome(values.size(), failed[0]);
    }
}
