package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

/** {@code ethip assembly}: the data of an assembly instance (class 4, attribute 3). */
@Command(name = "assembly", description = "Get and set the data of an assembly instance.",
        synopsisSubcommandLabel = "COMMAND")
public final class AssemblyCommand implements java.util.concurrent.Callable<Integer> {

    private static final ClassId ASSEMBLY = new ClassId(4);
    private static final AttributeId DATA = new AttributeId(3);

    @picocli.CommandLine.Spec
    private picocli.CommandLine.Model.CommandSpec spec;

    @picocli.CommandLine.Mixin
    private HelpOption help;

    /** Makes the command. */
    public AssemblyCommand() {
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getErr());
        return ExitCode.USAGE.code();
    }

    /** {@code ethip assembly get}. */
    @Command(name = "get", description = "Get the data of an assembly instance.")
    public static final class Get extends DeviceCommand {

        @Parameters(index = "1", paramLabel = "INSTANCE", description = "The instance number.")
        private long instance;

        /** Makes the command. */
        public Get(Context context) {
            super(context, "assembly get");
        }

        @Override
        public Integer call() {
            format();
            Device device = device();
            CipData d = await(client().getAttribute(device.target(), ASSEMBLY, new InstanceId(instance), DATA));
            emitTable(map("device", device.toString(), "instance", instance, "size", d.length(), "hex", d.hex()),
                    new Table("INSTANCE", "SIZE", "HEX").row(instance, d.length(), d.hex()));
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip assembly set}. */
    @Command(name = "set", description = "Set the data of an assembly instance. It asks for confirmation.")
    public static final class Set extends DeviceCommand {

        @Parameters(index = "1", paramLabel = "INSTANCE", description = "The instance number.")
        private long instance;

        @Parameters(index = "2", paramLabel = "OCTETS", description = "Hexadecimal text.")
        private String hex;

        /** Makes the command. */
        public Set(Context context) {
            super(context, "assembly set");
        }

        @Override
        public Integer call() {
            format();
            CipData data = Values.hex(hex);
            SafetyGate gate = new SafetyGate(context, "assembly set");
            gate.checkAllowed();
            Device device = device();
            var id = new InstanceId(instance);
            String before = null;
            try {
                before = await(client().getAttribute(device.target(), ASSEMBLY, id, DATA)).hex();
            } catch (EthipException e) {
                context.note("note: the data before cannot be read; the audit trail will not have it.");
            }
            Change change = new Change(device.toString(), "set-assembly", "assembly/" + instance, before, data.hex());
            boolean sent = gate.apply(List.of(change),
                    c -> await(client().setAttribute(device.target(), ASSEMBLY, id, DATA, data)));
            emitTable(map("device", device.toString(), "instance", instance, "before", before, "value", data.hex(),
                    "sent", sent), new Table("INSTANCE", "BEFORE", "VALUE", "SENT").row(instance, before, data.hex(),
                            sent ? "yes" : "no (dry run)"));
            return ExitCode.SUCCESS.code();
        }
    }
}
