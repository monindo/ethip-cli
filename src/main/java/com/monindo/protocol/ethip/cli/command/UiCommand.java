package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.BuildInfo;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Host;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.config.SiteProfile;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.safety.Confirmer;
import com.monindo.protocol.ethip.cli.ui.UiServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip ui}: explore devices in a web browser on this computer. */
@Command(name = "ui", description = "Explore devices in a web browser on this computer: discover, list tags, read "
        + "values, check health, and write a tag with a confirmation in the page. Listens on a loopback address only. "
        + "Runs until Ctrl+C.")
public final class UiCommand extends BaseCommand {

    @Option(names = "--listen", paramLabel = "ADDRESS:PORT", description = "The loopback address and the TCP port "
            + "of the page. Default: 127.0.0.1 and a free port. Other computers cannot connect.")
    private String listen;

    @Option(names = "--duration", paramLabel = "DURATION", description = "Stop after this time. Default: run until "
            + "Ctrl+C.")
    private String duration;

    /** Makes the command. */
    public UiCommand(Context context) {
        super(context, "ui");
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
    public Integer call() {
        if (context.options().dryRun() || context.options().yes()) {
            throw new CliException(ExitCode.USAGE, "--yes and --dry-run do not apply to ui: the page asks before "
                    + "each change");
        }
        Duration run = duration == null ? null : Durations.parse(duration).filter(d -> !d.isZero())
                .orElseThrow(() -> new CliException(ExitCode.USAGE, "--duration is a duration, for example 10m"));
        InetSocketAddress address = address();
        List<String> globals = new ArrayList<>(McpCommand.globals(context.options()));
        if (context.options().readOnly()) {
            globals.add("--read-only");
        }
        Host host = context.host();
        UiServer.Runner runner = new UiServer.Runner() {
            @Override
            public UiServer.Outcome run(List<String> args) {
                return outcome(McpCommand.command(globals, args, host));
            }

            @Override
            public UiServer.Outcome change(List<String> args, Confirmer confirmer) {
                return outcome(McpCommand.command(globals, args, host.forPage(confirmer)));
            }
        };
        UiServer.Info info = new UiServer.Info(context.session().profile().map(SiteProfile::name).orElse(null),
                context.session().readOnlyReason().orElse(null), BuildInfo.load().cli());
        try (UiServer server = UiServer.start(address, runner, info, host.clock(), context::trace)) {
            context.println(server.url().toString());
            context.note("ui: open the address above in a browser of this computer. It holds the key of this "
                    + "session: do not share it. " + (info.readOnly() == null ? "Each change asks for your "
                    + "confirmation in the page." : "Changes are refused, because " + info.readOnly() + ".")
                    + " Stop with Ctrl+C.");
            // Ctrl+C lets the request that runs end, so that a confirmed change is written to the audit trail.
            Thread hook = new Thread(server::close, "ethip-ui-stop");
            Runtime.getRuntime().addShutdownHook(hook);
            try {
                CountDownLatch never = new CountDownLatch(1);
                if (run == null) {
                    never.await();
                } else if (!never.await(run.toNanos(), TimeUnit.NANOSECONDS)) {
                    context.trace("the duration is over");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                Runtime.getRuntime().removeShutdownHook(hook);
            }
        } catch (IOException e) {
            throw new CliException(ExitCode.USAGE, "ui: cannot listen on " + Text.oneLine(listen == null
                    ? "127.0.0.1" : listen) + ": " + Text.oneLine(String.valueOf(e.getMessage())));
        }
        return ExitCode.SUCCESS.code();
    }

    private static UiServer.Outcome outcome(com.monindo.protocol.ethip.cli.mcp.McpServer.Outcome o) {
        return new UiServer.Outcome(o.code(), o.overflow() ? "" : o.out(),
                o.overflow() ? "the result is too large" : o.err());
    }

    private InetSocketAddress address() {
        if (listen == null) {
            return new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);
        }
        InetSocketAddress at = Device.address(listen, 8080);
        if (!at.getAddress().isLoopbackAddress()) {
            throw new CliException(ExitCode.USAGE, "--listen: the explorer listens on a loopback address only, "
                    + "such as 127.0.0.1:8080");
        }
        return at;
    }
}
