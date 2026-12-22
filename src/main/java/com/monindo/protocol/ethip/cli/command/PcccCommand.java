package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.ExitCode;
import picocli.CommandLine.Command;

/** {@code ethip pccc}: read and write for data file addresses only. */
@Command(name = "pccc", description = "Read and write the data files of SLC 500, MicroLogix and PLC-5 controllers. "
        + "Needs your originator identity.", synopsisSubcommandLabel = "COMMAND")
public final class PcccCommand implements java.util.concurrent.Callable<Integer> {

    @picocli.CommandLine.Spec
    private picocli.CommandLine.Model.CommandSpec spec;

    @picocli.CommandLine.Mixin
    private HelpOption help;

    /** Makes the command. */
    public PcccCommand() {
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getErr());
        return ExitCode.USAGE.code();
    }
}
