package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import com.monindo.protocol.ethip.client.pccc.FileType;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip write}: a tag or PCCC data. */
@Command(name = "write", description = "Write a tag or a PCCC address. The data type comes from the value read "
        + "before; --type gives it. It asks for confirmation.")
public final class WriteCommand extends DeviceCommand {

    @Parameters(index = "1", paramLabel = "NAME", description = "A tag or a PCCC address.")
    private String name;

    @Parameters(index = "2..*", arity = "1..*", paramLabel = "VALUE", description = "The values, one for each "
            + "element.")
    private List<String> values;

    @Option(names = "--type", paramLabel = "TYPE", description = "The data type, for example DINT or REAL.")
    private String type;

    /** Makes the command. */
    public WriteCommand(Context context) {
        super(context, "write");
    }

    private WriteCommand(Context context, String command) {
        super(context, command);
    }

    /** The command as {@code ethip pccc write}: PCCC addresses only. */
    public static WriteCommand pccc(Context context) {
        return new WriteCommand(context, "pccc write");
    }

    @Override
    public Integer call() {
        format();
        DataRef ref = DataRef.parse(name);
        if (ref instanceof DataRef.Attribute) {
            throw new CliException(ExitCode.USAGE, "write takes a tag or a PCCC address: use 'attr set' for a path");
        }
        if (isPccc() && !(ref instanceof DataRef.Pccc)) {
            throw new CliException(ExitCode.USAGE, "pccc write takes a PCCC address, for example N7:0");
        }
        if (values.size() > Limits.MAX_WRITE_VALUES) {
            throw new CliException(ExitCode.USAGE, "at most " + Limits.MAX_WRITE_VALUES + " values");
        }
        SafetyGate gate = new SafetyGate(context, "write");
        gate.checkAllowed();
        Device device = device();
        if (ref instanceof DataRef.Pccc p) {
            context.session().requireOriginator("PCCC");
            if (p.address().type() == FileType.STRING) {
                return writeStrings(gate, device, p);
            }
        }
        CipType explicit = type == null ? null : Values.type(type);
        TagValue before = null;
        try {
            before = ref instanceof DataRef.Tag t
                    ? await(logix(device).readTag(t.name(), values.size()))
                    : await(client().pccc(device.target()).read(((DataRef.Pccc) ref).address(), values.size()));
        } catch (EthipException e) {
            if (explicit == null) {
                throw e;
            }
            context.note("note: the value before cannot be read; the audit trail will not have it.");
        }
        CipType dataType = explicit != null ? explicit : Values.typeOf(before).orElseThrow(
                () -> new CliException(ExitCode.USAGE, "the tag is a structure: the CLI does not write structures"));
        List<CipValue> elements = values.stream().map(v -> Values.parse(v, dataType)).toList();
        TagValue value = new TagValue(elements);
        Change change = new Change(device.toString(), "write", ref.toString(),
                before == null ? null : Values.json(before), Values.json(value));
        boolean sent = gate.apply(List.of(change), c -> {
            if (ref instanceof DataRef.Tag t) {
                await(logix(device).writeTag(t.name(), value));
            } else {
                await(client().pccc(device.target()).write(((DataRef.Pccc) ref).address(), value));
            }
        });
        return done(device, ref, change, sent);
    }

    private int writeStrings(SafetyGate gate, Device device, DataRef.Pccc p) {
        var pccc = client().pccc(device.target());
        List<String> before = null;
        try {
            before = await(pccc.readStrings(p.address(), values.size()));
        } catch (EthipException e) {
            context.note("note: the value before cannot be read; the audit trail will not have it.");
        }
        Change change = new Change(device.toString(), "write", p.toString(), before, List.copyOf(values));
        boolean sent = gate.apply(List.of(change), c -> await(pccc.writeStrings(p.address(), values)));
        return done(device, p, change, sent);
    }

    private int done(Device device, DataRef ref, Change change, boolean sent) {
        Map<String, Object> doc = map("device", device.toString(), "name", ref.toString(), "before", change.before(),
                "value", change.value(), "sent", sent);
        Table table = new Table("NAME", "BEFORE", "VALUE", "SENT").row(ref, change.before(), change.value(),
                sent ? "yes" : "no (dry run)");
        emitTable(doc, table);
        return ExitCode.SUCCESS.code();
    }
}
