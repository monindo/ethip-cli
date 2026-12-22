package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.util.List;
import picocli.CommandLine.Command;

/** {@code ethip programs}: the programs of a Logix controller. */
@Command(name = "programs", description = "List the programs of a Logix controller.")
public final class ProgramsCommand extends DeviceCommand {

    /** Makes the command. */
    public ProgramsCommand(Context context) {
        super(context, "programs");
    }

    @Override
    public Integer call() {
        format();
        Device device = device();
        List<String> programs = await(logix(device).listPrograms());
        Table table = new Table("PROGRAM");
        programs.forEach(table::row);
        emitTable(map("device", device.toString(), "programs", programs), table);
        return ExitCode.SUCCESS.code();
    }
}
