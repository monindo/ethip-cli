package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip attr}: CIP object attributes. */
@Command(name = "attr", description = "Get and set the attributes of CIP objects.",
        synopsisSubcommandLabel = "COMMAND")
public final class AttrCommand implements java.util.concurrent.Callable<Integer> {

    @picocli.CommandLine.Spec
    private picocli.CommandLine.Model.CommandSpec spec;

    @picocli.CommandLine.Mixin
    private HelpOption help;

    /** Makes the command. */
    public AttrCommand() {
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getErr());
        return ExitCode.USAGE.code();
    }

    /** The little-endian octets of a value of a data type. */
    static CipData encode(String text, String type) {
        var v = Values.parse(text, Values.type(type));
        ByteBuffer b = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        var t = Values.typeOf(TagValue.of(v)).orElseThrow();
        switch (v) {
            case com.monindo.protocol.ethip.CipValue.Bool x -> b.put((byte) (x.value() ? 1 : 0));
            case com.monindo.protocol.ethip.CipValue.Integral x -> b.putLong(x.value());
            case com.monindo.protocol.ethip.CipValue.Floating x -> {
                if (t.size() == 4) {
                    b.putFloat((float) x.value());
                } else {
                    b.putDouble(x.value());
                }
            }
            case com.monindo.protocol.ethip.CipValue.Structure x -> throw new IllegalStateException();
        }
        return CipData.of(java.util.Arrays.copyOf(b.array(), t.size()));
    }

    /** {@code ethip attr get}. */
    @Command(name = "get", description = "Get one attribute, for example identity/1/7.")
    public static final class Get extends DeviceCommand {

        @Parameters(index = "1", paramLabel = "PATH", description = "class/instance/attribute; a class is a name or "
                + "a number.")
        private String path;

        /** Makes the command. */
        public Get(Context context) {
            super(context, "attr get");
        }

        @Override
        public Integer call() {
            format();
            DataRef.Attribute a = DataRef.path(path);
            if (a.attribute().isEmpty()) {
                throw new CliException(ExitCode.USAGE, "attr get needs class/instance/attribute; use 'attr list' "
                        + "for all attributes");
            }
            Device device = device();
            Reads.Value v = Reads.read(context.session(), device, a, 1);
            emitTable(map("device", device.toString(), "path", a.toString(), "hex", v.json()),
                    new Table("PATH", "HEX").row(a, v.text()));
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip attr list}. */
    @Command(name = "list", description = "Get all attributes of an instance (Get_Attributes_All), as octets.")
    public static final class ListAttributes extends DeviceCommand {

        @Parameters(index = "1", paramLabel = "PATH", description = "class/instance.")
        private String path;

        /** Makes the command. */
        public ListAttributes(Context context) {
            super(context, "attr list");
        }

        @Override
        public Integer call() {
            format();
            DataRef.Attribute a = DataRef.path(path);
            if (a.attribute().isPresent()) {
                throw new CliException(ExitCode.USAGE, "attr list takes class/instance");
            }
            Device device = device();
            Reads.Value v = Reads.read(context.session(), device, a, 1);
            emitTable(map("device", device.toString(), "path", a.toString(), "hex", v.json()),
                    new Table("PATH", "HEX").row(a, v.text()));
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip attr set}. */
    @Command(name = "set", description = "Set one attribute. It asks for confirmation.")
    public static final class Set extends DeviceCommand {

        @Parameters(index = "1", paramLabel = "PATH", description = "class/instance/attribute.")
        private String path;

        @Parameters(index = "2", arity = "0..1", paramLabel = "VALUE", description = "A value of --type.")
        private String value;

        @Option(names = "--hex", paramLabel = "OCTETS", description = "The octets to set, in place of VALUE.")
        private String hex;

        @Option(names = "--type", paramLabel = "TYPE", description = "The data type of VALUE, for example UINT.")
        private String type;

        /** Makes the command. */
        public Set(Context context) {
            super(context, "attr set");
        }

        @Override
        public Integer call() {
            format();
            DataRef.Attribute a = DataRef.path(path);
            if (a.attribute().isEmpty() || (value == null) == (hex == null) || value != null && type == null) {
                throw new CliException(ExitCode.USAGE, "give class/instance/attribute and --hex, or a VALUE with "
                        + "--type");
            }
            CipData data = hex != null ? Values.hex(hex) : encode(value, type);
            SafetyGate gate = new SafetyGate(context, "attr set");
            gate.checkAllowed();
            Device device = device();
            var cls = new ClassId(a.classId());
            var instance = new InstanceId(a.instance());
            var attribute = new AttributeId(a.attribute().getAsInt());
            String before = null;
            try {
                before = await(client().getAttribute(device.target(), cls, instance, attribute)).hex();
            } catch (EthipException e) {
                context.note("note: the value before cannot be read; the audit trail will not have it.");
            }
            Change change = new Change(device.toString(), "set-attribute", a.toString(), before, data.hex());
            boolean sent = gate.apply(List.of(change),
                    c -> await(client().setAttribute(device.target(), cls, instance, attribute, data)));
            emitTable(map("device", device.toString(), "path", a.toString(), "before", before, "value", data.hex(),
                    "sent", sent), new Table("PATH", "BEFORE", "VALUE", "SENT").row(a, before, data.hex(),
                            sent ? "yes" : "no (dry run)"));
            return ExitCode.SUCCESS.code();
        }
    }
}
