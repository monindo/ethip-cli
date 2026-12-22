package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.client.EthipClient;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import java.util.OptionalInt;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** A command that talks to one device. */
abstract class DeviceCommand extends BaseCommand {

    @Parameters(index = "0", paramLabel = "DEVICE",
            description = "host[:port], an alias of the site profile, or host/port,link (a route).")
    private String spec;

    @Option(names = "--slot", paramLabel = "N", description = "The controller is in this slot of the chassis.")
    private Integer slot;

    DeviceCommand(Context context, String command) {
        super(context, command);
    }

    /** The device of the run. */
    final Device device() {
        return context.session().device(spec, slot == null ? OptionalInt.empty() : OptionalInt.of(slot));
    }

    /** The client of the run. */
    final EthipClient client() {
        return context.session().client();
    }

    /** The tag services of the device. */
    final LogixClient logix(Device device) {
        return client().logix(device.target());
    }
}
