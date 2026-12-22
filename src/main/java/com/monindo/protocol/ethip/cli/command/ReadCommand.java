package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.util.ArrayList;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip read}: tags, PCCC data and attributes. */
@Command(name = "read", description = "Read tags (Counter, Program:Main.Speed[2]), PCCC addresses (N7:0) or CIP paths "
        + "(identity/1/7). Without an attribute, a path gives all attributes.")
public final class ReadCommand extends DeviceCommand {

    @Parameters(index = "1..*", arity = "1..*", paramLabel = "NAME", description = "The data names.")
    private List<String> names;

    @Option(names = "--count", paramLabel = "N", defaultValue = "1", description = "The number of elements of each "
            + "tag or PCCC address.")
    private int count;

    /** Makes the command. */
    public ReadCommand(Context context) {
        super(context, "read");
    }

    private ReadCommand(Context context, String command) {
        super(context, command);
    }

    /** The command as {@code ethip pccc read}: PCCC addresses only. */
    public static ReadCommand pccc(Context context) {
        return new ReadCommand(context, "pccc read");
    }

    @Override
    public Integer call() {
        format();
        if (names.size() > Limits.MAX_NAMES) {
            throw new CliException(ExitCode.USAGE, "at most " + Limits.MAX_NAMES + " names");
        }
        if (count < 1 || count > 0xFFFF) {
            throw new CliException(ExitCode.USAGE, "--count is 1 to 65535");
        }
        List<DataRef> refs = names.stream().map(DataRef::parse).toList();
        if (isPccc() && !refs.stream().allMatch(DataRef.Pccc.class::isInstance)) {
            throw new CliException(ExitCode.USAGE, "pccc read takes PCCC addresses, for example N7:0");
        }
        Device device = device();
        Table table = new Table("NAME", "TYPE", "VALUE", "ERROR");
        List<Object> values = new ArrayList<>();
        int ok = 0;
        EthipException first = null;
        for (DataRef ref : refs) {
            try {
                Reads.Value v = Reads.read(context.session(), device, ref, count);
                table.row(ref, v.type(), v.text(), null);
                values.add(map("name", ref.toString(), "type", v.type(), "value", v.json(), "error", null));
                ok++;
            } catch (EthipException e) {
                first = first == null ? e : first;
                String why = e.getMessage();
                table.row(ref, null, null, why);
                values.add(map("name", ref.toString(), "type", null, "value", null, "error", why));
            }
        }
        if (ok == 0 && first != null) {
            throw first;
        }
        emitTable(map("device", device.toString(), "values", values), table);
        return outcome(ok, refs.size() - ok);
    }
}
