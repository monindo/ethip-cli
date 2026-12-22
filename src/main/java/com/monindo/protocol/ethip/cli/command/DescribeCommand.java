package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/**
 * {@code ethip describe}: every command, its options and outputs, and the exit codes, in JSON for programs and
 * agents, or as the Markdown page of the command reference.
 */
@Command(name = "describe", description = "Describe every command, its options and outputs, and the exit "
        + "codes: in JSON for programs and agents, or as the Markdown command reference.")
public final class DescribeCommand implements Callable<Integer>, Documented {

    /** The schema of the JSON output. */
    public static final String SCHEMA = "ethip-cli/describe/1";

    private static final List<OutputFormat> OUTPUTS = List.of(OutputFormat.JSON, OutputFormat.MD);

    private final Context context;

    @Spec
    private CommandSpec spec;

    @Mixin
    private HelpOption help;

    /**
     * Makes the command.
     *
     * @param context the streams and global options of the run
     */
    public DescribeCommand(Context context) {
        this.context = Objects.requireNonNull(context, "context");
    }

    @Override
    public List<OutputFormat> outputs() {
        return OUTPUTS;
    }

    @Override
    public String schema() {
        return SCHEMA;
    }

    @Override
    public Integer call() {
        OutputFormat format = context.format("describe", OUTPUTS);
        Description.Cli cli = Description.of(spec.root());
        if (format == OutputFormat.MD) {
            context.print(ReferencePage.render(cli));
        } else {
            context.println(Json.write(cli.toJson(), true));
        }
        return ExitCode.SUCCESS.code();
    }
}
