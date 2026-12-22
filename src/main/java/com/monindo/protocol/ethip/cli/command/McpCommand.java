package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.BuildInfo;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Host;
import com.monindo.protocol.ethip.cli.Main;
import com.monindo.protocol.ethip.cli.RootCommand;
import com.monindo.protocol.ethip.cli.config.SiteProfile;
import com.monindo.protocol.ethip.cli.mcp.McpServer;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import com.monindo.protocol.ethip.cli.safety.Confirmer;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip mcp}: the tools of the CLI for an AI agent. */
@Command(name = "mcp", description = "Serve the tools of the CLI to an AI agent with the Model Context Protocol "
        + "(MCP), on standard input and output. The tools are read-only, unless --allow-write is given. Stops when "
        + "standard input closes.")
public final class McpCommand extends BaseCommand {

    /** The most characters of the output of one command of a tool call. */
    private static final int MAX_OUTPUT_CHARS = 64 << 20;
    /** The most characters of the error output of one command of a tool call. */
    private static final int MAX_ERROR_CHARS = 64 * 1024;

    @Option(names = "--allow-write", description = "Also serve the tool write. It changes only the tags that the "
            + "mcp.writable list of the site profile names. Needs a site profile that is not read-only.")
    private boolean allowWrite;

    @Option(names = "--validate-each-write", description = "With --allow-write: the person confirms each write in "
            + "the agent's application (MCP elicitation) before it is sent. A client that cannot ask cannot write.")
    private boolean validateEachWrite;

    /** Makes the command. */
    public McpCommand(Context context) {
        super(context, "mcp");
    }

    @Override
    public List<OutputFormat> outputs() {
        return List.of();
    }

    @Override
    public String schema() {
        return null;
    }

    @Override
    public Integer call() throws IOException, InterruptedException {
        String site = context.session().profile().map(SiteProfile::name).orElse(null);
        Optional<McpServer.Writes> writes = writes();
        Path files = context.session().dirs().state().resolve("mcp");
        List<String> globals = globals(context.options());
        Host host = context.host();
        McpServer.Runner runner = new McpServer.Runner() {
            @Override
            public McpServer.Outcome run(List<String> args) {
                // The server gives --read-only to the command of a read tool.
                return command(globals, args, host.forAgent(question -> Optional.empty()));
            }

            @Override
            public McpServer.Outcome change(List<String> args, Confirmer confirmer) {
                return command(globals, args, host.forAgent(confirmer));
            }
        };
        McpServer server = new McpServer(host.stdin(), context::println, runner, context::trace,
                BuildInfo.load().cli(), files, host.clock(), writes);
        context.note("mcp: ready: " + (writes.isEmpty() ? "read-only tools" : "read tools, and the tool write for "
                + writes.get().allowed()) + (site == null ? "" : ", site " + site));
        server.run();
        context.note("mcp: standard input closed");
        return ExitCode.SUCCESS.code();
    }

    static McpServer.Outcome command(List<String> globals, List<String> args, Host host) {
        Capture out = new Capture(MAX_OUTPUT_CHARS);
        Capture err = new Capture(MAX_ERROR_CHARS);
        List<String> all = new ArrayList<>(globals);
        all.addAll(args);
        int code = Main.run(all.toArray(String[]::new), new PrintWriter(out, true), new PrintWriter(err, true),
                false, host);
        return new McpServer.Outcome(code, out.toString(), err.toString(), out.overflow());
    }

    private Optional<McpServer.Writes> writes() {
        if (validateEachWrite && !allowWrite) {
            throw new CliException(ExitCode.USAGE, "--validate-each-write goes with --allow-write");
        }
        if (!allowWrite) {
            return Optional.empty();
        }
        if (context.options().dryRun() || context.options().yes()) {
            throw new CliException(ExitCode.USAGE, "--allow-write: --yes and --dry-run do not apply to mcp");
        }
        Optional<String> lock = context.session().readOnlyReason();
        if (lock.isPresent()) {
            throw new CliException(ExitCode.USAGE, "--allow-write: the changes are refused, because " + lock.get());
        }
        List<String> allowed = context.session().profile().map(SiteProfile::writable).orElse(List.of());
        if (allowed.isEmpty()) {
            throw new CliException(ExitCode.USAGE, "--allow-write needs a site profile (--site) whose mcp.writable "
                    + "list names the devices and tags that an agent may write");
        }
        String text = allowed.size() <= 20 ? String.join("; ", allowed)
                : String.join("; ", allowed.subList(0, 20)) + "; and " + (allowed.size() - 20) + " more";
        return Optional.of(new McpServer.Writes(text, validateEachWrite));
    }

    /** The global options of {@code mcp} that each tool call keeps. */
    static List<String> globals(RootCommand r) {
        List<String> g = new ArrayList<>();
        add(g, "--site", r.site());
        add(g, "--broadcast", r.broadcast());
        add(g, "--originator", r.originator());
        add(g, "--timeout", r.timeout());
        if (r.anomalyReports()) {
            g.add("--anomaly-reports");
        }
        return g;
    }

    private static void add(List<String> g, String option, String value) {
        if (value != null) {
            g.add(option + "=" + value);
        }
    }

    /** Keeps what a command writes, up to a limit; beyond it, the text is cut. */
    private static final class Capture extends Writer {

        private final StringBuilder sb = new StringBuilder();
        private final int max;
        private boolean overflow;

        Capture(int max) {
            this.max = max;
        }

        @Override
        public synchronized void write(char[] chars, int off, int len) {
            int room = max - sb.length();
            overflow |= len > room;
            sb.append(chars, off, Math.max(0, Math.min(len, room)));
        }

        @Override
        public void flush() {
            // Nothing is buffered.
        }

        @Override
        public void close() {
            // Nothing to release.
        }

        synchronized boolean overflow() {
            return overflow;
        }

        @Override
        public synchronized String toString() {
            return sb.toString();
        }
    }
}
