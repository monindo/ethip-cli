package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipPath;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.ServiceCode;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import com.monindo.protocol.ethip.client.ServiceRequest;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip reset}: the Reset service of the Identity object. */
@Command(name = "reset", description = "Reset a device (Reset service of its Identity object). The device can stop "
        + "controlling its process. It asks for confirmation.")
public final class ResetCommand extends DeviceCommand {

    @Option(names = "--type", paramLabel = "N", description = "0: power cycle; 1: factory defaults; 2: factory "
            + "defaults, keep the network settings.")
    private Integer type;

    /** Makes the command. */
    public ResetCommand(Context context) {
        super(context, "reset");
    }

    @Override
    public Integer call() {
        format();
        if (type != null && (type < 0 || type > 2)) {
            throw new CliException(ExitCode.USAGE, "--type is 0, 1 or 2");
        }
        SafetyGate gate = new SafetyGate(context, "reset");
        gate.checkAllowed();
        Device device = device();
        context.diagnostic("warning: a reset can stop the device and the process that it controls"
                + (type != null && type > 0 ? "; type " + type + " erases its configuration." : "."));
        Change change = new Change(device.toString(), "reset", "identity/1", null, type);
        boolean sent = gate.apply(List.of(change), c -> await(client().send(device.target(), new ServiceRequest(
                ServiceCode.RESET, CipPath.of(new ClassId(1), new InstanceId(1)),
                type == null ? CipData.empty() : CipData.of(new byte[] {type.byteValue()})))).requireSuccess());
        emitTable(map("device", device.toString(), "sent", sent),
                new Table("DEVICE", "SENT").row(device, sent ? "yes" : "no (dry run)"));
        return ExitCode.SUCCESS.code();
    }
}
