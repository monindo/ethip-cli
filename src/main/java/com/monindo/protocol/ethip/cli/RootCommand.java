package com.monindo.protocol.ethip.cli;

import com.monindo.protocol.ethip.cli.output.OutputFormat;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import picocli.CommandLine.Command;
import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.IVersionProvider;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ScopeType;
import picocli.CommandLine.Spec;
import picocli.CommandLine.TypeConversionException;

/**
 * The root command {@code ethip}, and the global options. Each global option applies to every command; picocli sets
 * the field of this object when the option is given after any command name. A field is {@code null} when its option
 * is not given, so that the environment and the site profile can give the value.
 */
@Command(name = "ethip", mixinStandardHelpOptions = true, versionProvider = RootCommand.Versions.class,
        synopsisSubcommandLabel = "COMMAND",
        description = "Find, read and write EtherNet/IP devices and tags, be a device, "
                 + "simulate a controller, and work with AI agents.")
public final class RootCommand implements Callable<Integer> {

    @Spec
    private CommandSpec spec;

    @Option(names = {"-o", "--output"}, paramLabel = "FORMAT", scope = ScopeType.INHERIT,
            converter = RootCommand.FormatConverter.class,
            description = "Output format: table, json, jsonl, csv or md, as the command allows. "
                    + "Default: table on a terminal when the command has a table, else json.")
    private OutputFormat output;

    @Option(names = "--site", paramLabel = "NAME", scope = ScopeType.INHERIT,
            description = "The site profile to use. Default: the ETHIP_SITE environment variable, else the site of "
                    + "'ethip site use'. An empty value, --site=, uses no site.")
    private String site;

    @Option(names = "--broadcast", paramLabel = "ADDRESS[:PORT]", scope = ScopeType.INHERIT,
            description = "The broadcast address of the subnet, for discovery. No default: without it and without a "
                    + "site profile, discovery stops with exit code 2.")
    private String broadcast;

    @Option(names = "--originator", paramLabel = "VENDOR:SERIAL", scope = ScopeType.INHERIT,
            description = "Your ODVA vendor id and a serial number unique for it. Needed for PCCC, class 3 and I/O "
                    + "connections. No default.")
    private String originator;

    @Option(names = "--timeout", paramLabel = "DURATION", scope = ScopeType.INHERIT,
            description = "The time to wait for an answer, 100ms to 60s. Default: the library default, or the "
                    + "timeout of the site profile.")
    private String timeout;

    @Option(names = "--yes", scope = ScopeType.INHERIT,
            description = "Confirm the change without a question. Needed to change a device when no terminal can ask.")
    private boolean yes;

    @Option(names = "--dry-run", scope = ScopeType.INHERIT,
            description = "Show the requests that would change a device and the values before; send no change.")
    private boolean dryRun;

    @Option(names = "--read-only", scope = ScopeType.INHERIT,
            description = "Refuse every change, with exit code 5. Also ETHIP_READ_ONLY=1, or read-only: true in the "
                    + "site profile.")
    private boolean readOnly;

    @Option(names = "--anomaly-reports", scope = ScopeType.INHERIT,
            description = "Write a report of each protocol anomaly of a device on standard error, as one line.")
    private boolean anomalyReports;

    @Option(names = "--verbose", scope = ScopeType.INHERIT,
            description = "Write each request and its time on standard error.")
    private boolean verbose;

    @Option(names = "--quiet", scope = ScopeType.INHERIT,
            description = "Write the data only: no notes and no warnings on standard error. Errors stay.")
    private boolean quiet;

    /** The output format given on the command line, or {@code null} when none was given. */
    public OutputFormat output() {
        return output;
    }

    /** {@code --site}, or {@code null}. */
    public String site() {
        return site;
    }

    /** {@code --broadcast}, or {@code null}. */
    public String broadcast() {
        return broadcast;
    }

    /** {@code --originator}, or {@code null}. */
    public String originator() {
        return originator;
    }

    /** {@code --timeout}, or {@code null}. */
    public String timeout() {
        return timeout;
    }

    /** Whether {@code --yes} was given. */
    public boolean yes() {
        return yes;
    }

    /** Whether {@code --dry-run} was given. */
    public boolean dryRun() {
        return dryRun;
    }

    /** Whether {@code --read-only} was given. */
    public boolean readOnly() {
        return readOnly;
    }

    /** Whether {@code --anomaly-reports} was given. */
    public boolean anomalyReports() {
        return anomalyReports;
    }

    /** Turns the anomaly reports on for this run, as {@code probe} does. */
    public void collectAnomalyReports() {
        anomalyReports = true;
    }

    /** Whether {@code --verbose} was given. */
    public boolean verbose() {
        return verbose;
    }

    /** Whether {@code --quiet} was given. */
    public boolean quiet() {
        return quiet;
    }

    /** Without a command: the usage on standard error, and a usage error. */
    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getErr());
        return ExitCode.USAGE.code();
    }

    /** The text of {@code ethip --version}. */
    public static final class Versions implements IVersionProvider {

        /** Called by picocli. */
        public Versions() {
            // nothing to set
        }

        @Override
        public String[] getVersion() {
            return new String[] {"ethip " + BuildInfo.load().cli()};
        }
    }

    /**
     * Reads an output format from its name on the command line, in lower case. It is here, and not in the output
     * package, because only the command packages are open to picocli.
     */
    public static final class FormatConverter implements ITypeConverter<OutputFormat> {

        /** Called by picocli. */
        public FormatConverter() {
            // nothing to set
        }

        @Override
        public OutputFormat convert(String value) {
            for (OutputFormat f : OutputFormat.values()) {
                if (f.label().equals(value)) {
                    return f;
                }
            }
            throw new TypeConversionException("expected one of " + Arrays.stream(OutputFormat.values())
                    .map(OutputFormat::label).collect(Collectors.joining(", ")) + " but was '" + value + "'");
        }
    }
}
