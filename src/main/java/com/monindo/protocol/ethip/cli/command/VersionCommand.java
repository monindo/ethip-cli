package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.BuildInfo;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;

/** {@code ethip version}: the version of the CLI, of the libraries that it was built with, and the runtime. */
@Command(name = "version", description = "Show the version of the CLI, of the EtherNet/IP libraries that it was built "
        + "with, and of the runtime.")
public final class VersionCommand implements Callable<Integer>, Documented {

    /** The schema of the JSON output. */
    public static final String SCHEMA = "ethip-cli/version/1";

    private static final List<OutputFormat> OUTPUTS = List.of(OutputFormat.TABLE, OutputFormat.JSON);

    private final Context context;

    @Mixin
    private HelpOption help;

    /**
     * Makes the command.
     *
     * @param context the streams and global options of the run
     */
    public VersionCommand(Context context) {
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
        OutputFormat format = context.format("version", OUTPUTS);
        BuildInfo build = BuildInfo.load();
        String runtime = BuildInfo.runtime();
        if (format == OutputFormat.JSON) {
            Map<String, Object> libraries = new LinkedHashMap<>();
            libraries.put("ethip-common", build.common());
            libraries.put("ethip-client", build.client());
            libraries.put("ethip-server", build.server());
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("schema", SCHEMA);
            doc.put("cli", build.cli());
            doc.put("libraries", libraries);
            doc.put("runtime", runtime);
            context.println(Json.write(doc, true));
        } else {
            context.println("ethip         " + build.cli());
            context.println("ethip-common  " + build.common());
            context.println("ethip-client  " + build.client());
            context.println("ethip-server  " + build.server());
            context.println("runtime        " + runtime);
        }
        return ExitCode.SUCCESS.code();
    }
}
