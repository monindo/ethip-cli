package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.ServiceCode;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.ClassNames;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import com.monindo.protocol.ethip.client.ServiceReply;
import com.monindo.protocol.ethip.client.ServiceRequest;
import java.util.List;
import java.util.Set;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip service}: any CIP service. */
@Command(name = "service", description = "Send any CIP service to a path. A service that is not a known read asks for "
        + "confirmation.")
public final class ServiceCommand extends DeviceCommand {

    /** Get_Attributes_All, Get_Attribute_List, Get_Attribute_Single and Get_Instance_Attribute_List. */
    private static final Set<Integer> READS = java.util.Set.of(0x01, 0x03, 0x0E, 0x55);

    @Parameters(index = "1", paramLabel = "SERVICE", description = "The service code, 0 to 0x7F.")
    private String service;

    @Parameters(index = "2", paramLabel = "PATH", description = "class/instance[/attribute].")
    private String path;

    @Option(names = "--data", paramLabel = "OCTETS", description = "The request data, in hexadecimal text.")
    private String data;

    /** Makes the command. */
    public ServiceCommand(Context context) {
        super(context, "service");
    }

    @Override
    public Integer call() {
        format();
        int code = ClassNames.number(service, 0x7F)
                .orElseThrow(() -> new CliException(ExitCode.USAGE, "the service code is 0 to 0x7F"));
        DataRef.Attribute a = DataRef.path(path);
        CipData request = data == null ? CipData.empty() : Values.hex(data);
        boolean read = READS.contains(code);
        SafetyGate gate = new SafetyGate(context, "service");
        if (!read) {
            gate.checkAllowed();
        }
        Device device = device();
        ServiceReply[] reply = new ServiceReply[1];
        Runnable send = () -> reply[0] = await(client().send(device.target(),
                new ServiceRequest(new ServiceCode(code), a.path(), request)));
        boolean sent = true;
        if (read) {
            send.run();
        } else {
            Change change = new Change(device.toString(), "service 0x" + Integer.toHexString(code), a.toString(),
                    null, request.hex());
            sent = gate.apply(List.of(change), c -> {
                send.run();
                reply[0].requireSuccess();
            });
        }
        if (!sent) {
            emitTable(map("device", device.toString(), "sent", false), new Table("SENT").row("no (dry run)"));
            return ExitCode.SUCCESS.code();
        }
        ServiceReply r = reply[0];
        r.requireSuccess();
        emitTable(map("device", device.toString(), "status", r.status().general(), "hex", r.data().hex()),
                new Table("STATUS", "HEX").row(r.status().general(), r.data().hex()));
        return ExitCode.SUCCESS.code();
    }
}
