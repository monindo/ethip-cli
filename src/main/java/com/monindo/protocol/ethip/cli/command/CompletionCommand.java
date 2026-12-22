package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code ethip completion}: the completion script of a shell. */
@Command(name = "completion", description = "Print the completion script of a shell: bash, zsh, fish or powershell. "
        + "The script completes the commands, the options, the site names and the device aliases "
        + "of the site; it never reads the network. Load it in bash with: source <(ethip completion bash).")
public final class CompletionCommand extends BaseCommand {

    private static final List<String> SHELLS = List.of("bash", "zsh", "fish", "powershell");
    private static final List<OutputFormat> OUTPUTS = List.of(OutputFormat.TABLE);

    @Parameters(index = "0", paramLabel = "SHELL", description = "The shell: bash, zsh, fish or powershell.")
    private String shell;

    @Spec
    private CommandSpec spec;

    /**
     * Makes the command.
     *
     * @param context the run
     */
    public CompletionCommand(Context context) {
        super(context, "completion");
    }

    @Override
    public List<OutputFormat> outputs() {
        return OUTPUTS;
    }

    @Override
    public String schema() {
        return null;
    }

    @Override
    public Integer call() {
        if (!SHELLS.contains(shell)) {
            throw new CliException(ExitCode.USAGE, "the shell must be one of " + String.join(", ", SHELLS));
        }
        context.print(Completion.script(Description.of(spec.root()), shell));
        return ExitCode.SUCCESS.code();
    }
}
