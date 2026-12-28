package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.util.ArrayList;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip ping}: the time of an identity read. */
@Command(name = "ping", description = "Measure the time of an identity read of a device.")
public final class PingCommand extends DeviceCommand {

    @Option(names = "--count", paramLabel = "N", defaultValue = "4", description = "The number of reads, 1 to 100.")
    private int count;

    /** Makes the command. */
    public PingCommand(Context context) {
        super(context, "ping");
    }

    @Override
    public Integer call() {
        format();
        if (count < 1 || count > 100) {
            throw new CliException(ExitCode.USAGE, "--count is 1 to 100");
        }
        Device device = device();
        Table table = new Table("SEQUENCE", "MILLISECONDS", "ERROR");
        List<Object> replies = new ArrayList<>();
        int ok = 0;
        EthipException first = null;
        for (int i = 1; i <= count && !context.stopRequested(); i++) {
            long start = System.nanoTime();
            Double ms = null;
            String error = null;
            try {
                Identities.read(client(), device);
                ms = Math.round((System.nanoTime() - start) / 1000.0) / 1000.0;
                ok++;
            } catch (EthipException e) {
                first = first == null ? e : first;
                error = e.getMessage();
            }
            table.row(i, ms, error);
            context.progress(String.valueOf(i), error, i, count);
            replies.add(map("sequence", i, "milliseconds", ms, "error", error));
        }
        emitTable(map("device", device.toString(), "replies", replies, "answered", ok), table);
        if (ok == 0 && first != null) {
            throw first;
        }
        return ok == count ? ExitCode.SUCCESS.code() : ExitCode.PARTIAL.code();
    }
}
