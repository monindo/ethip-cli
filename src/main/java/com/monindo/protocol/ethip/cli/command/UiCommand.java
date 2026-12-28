package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.BuildInfo;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Host;
import com.monindo.protocol.ethip.cli.Main;
import com.monindo.protocol.ethip.cli.RootCommand;
import com.monindo.protocol.ethip.cli.Session;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.config.Profiles;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.config.SiteProfile;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.safety.Confirmer;
import com.monindo.protocol.ethip.cli.ui.Browser;
import com.monindo.protocol.ethip.cli.ui.Settings;
import com.monindo.protocol.ethip.cli.ui.UiServer;
import com.monindo.protocol.ethip.client.EthipTarget;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip ui}: work with devices in a web browser on this computer. */
@Command(name = "ui", description = "Work with devices in a web browser on this computer: every command of ethip has "
        + "its place in the page, and each change asks for a confirmation there. Listens on a loopback address only. "
        + "Runs until Ctrl+C.")
public final class UiCommand extends BaseCommand {

    private static final int MAX_CONFIGURATIONS = 32;

    @Option(names = "--listen", paramLabel = "ADDRESS:PORT", description = "The loopback address and the TCP port "
            + "of the page. Default: 127.0.0.1 and a free port. Other computers cannot connect.")
    private String listen;

    @Option(names = "--duration", paramLabel = "DURATION", description = "Stop after this time. Default: run until "
            + "Ctrl+C.")
    private String duration;

    @Option(names = "--open", description = "Also open the page in the default browser. The address does not appear in "
            + "the list of the processes.")
    private boolean open;

    @Option(names = "--serve-config", paramLabel = "FILE", description = "A configuration of 'ethip serve' that the "
            + "page can run; repeat it, at most 32 times. A configuration can start programs: the page runs only the "
            + "files given here.")
    private List<Path> configurations = new ArrayList<>();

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
        RootCommand o = context.options();
        Settings settings = new Settings(o.site(), o.broadcast(), o.originator(), o.timeout(), o.anomalyReports());
        if (configurations.size() > MAX_CONFIGURATIONS) {
            throw new CliException(ExitCode.USAGE, "--serve-config: at most " + MAX_CONFIGURATIONS + " files");
        }
        for (Path c : configurations) {
            if (!Files.isRegularFile(context.host().directory().resolve(c))) {
                throw new CliException(ExitCode.USAGE, "--serve-config: there is no file "
                        + Text.oneLine(c.toString()));
            }
        }
        AtomicReference<Browser> browser = new AtomicReference<>();
        UiServer.Session session = new UiServer.Session(context.host().clock(), context::trace, () -> done(browser),
                context.session().dirs().state(), configurations.stream().map(Path::toString).toList());
        try (UiServer server = UiServer.start(address, new Commands(context), settings, session)) {
            context.println(server.url().toString());
            String lock = server.info().readOnly();
            context.note("ui: open the address above in a browser of this computer. It holds the key of this "
                    + "session: do not share it. " + (lock == null ? "Each change asks for your confirmation in the "
                    + "page." : "Changes are refused, because " + lock + ".") + " Stop with Ctrl+C.");
            if (open) {
                open(server, browser);
            }
            // Ctrl+C lets the jobs end, so that a confirmed change is written to the audit trail.
            Thread hook = new Thread(() -> end(server), "ethip-ui-stop");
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
                end(server);
            }
        } catch (IOException e) {
            throw new CliException(ExitCode.USAGE, "ui: cannot listen on " + Text.oneLine(listen == null
                    ? "127.0.0.1" : listen) + ": " + Text.oneLine(String.valueOf(e.getMessage())));
        } finally {
            done(browser);
        }
        return ExitCode.SUCCESS.code();
    }

    /** Lets the jobs end, and names the reports that a person still needs. */
    private void end(UiServer server) {
        if (server.changing()) {
            context.note("ui: a job that can change a device runs: waiting for its end.");
        }
        server.close();
        server.kept().forEach(d -> context.diagnostic("ui: a value of a device was not put back. The report stays in "
                + d));
    }

    private void open(UiServer server, AtomicReference<Browser> browser) {
        try {
            browser.set(Browser.open(context.host(), context.session().dirs().state(), server.url(),
                    ProcessBuilder::start));
        } catch (IOException e) {
            context.note("ui: the browser cannot be started: " + SecureFiles.reason(e) + ". Open the address above.");
        }
    }

    /** The browser has the keys: the file that led it here goes away. */
    private static void done(AtomicReference<Browser> browser) {
        Browser b = browser.getAndSet(null);
        if (b != null) {
            b.close();
        }
    }

    /** Runs the commands of the page in this process. */
    private record Commands(Context context, String lock) implements UiServer.Runner {

        /** A read-only lock at the start stays, also when the page takes another site. */
        Commands(Context context) {
            this(context, context.session().readOnlyReason().orElse(null));
        }

        @Override
        public int run(UiServer.Run r, Writer out, Writer err) {
            List<String> all = new ArrayList<>(r.globals());
            all.addAll(r.args());
            if (lock != null && !all.contains("--read-only")) {
                all.add(r.globals().size(), "--read-only");
            }
            Host host = context.host().forPage(r.confirmer(), r.stop(), r.progress());
            return Main.run(all.toArray(String[]::new), new PrintWriter(out, true), new PrintWriter(err, true), false,
                    r.directory() == null ? host : host.withDirectory(r.directory()));
        }

        @Override
        public boolean locked(String site) {
            Profiles profiles = context.session().profiles();
            Path file;
            try {
                file = profiles.file(site);
            } catch (CliException e) {
                // The command says what a name is.
                return false;
            }
            try {
                return Files.exists(file) && profiles.load(site).readOnly();
            } catch (CliException e) {
                // It can hold a lock.
                return true;
            }
        }

        @Override
        public UiServer.Info check(Settings settings) {
            RootCommand root = new RootCommand();
            new CommandLine(root).parseArgs(settings.globals().toArray(String[]::new));
            try (Context c = new Context(Writer.nullWriter(), Writer.nullWriter(), false, root, context.host())) {
                Session s = c.session();
                s.timeout();
                String broadcast = settings.broadcast() != null ? settings.broadcast()
                        : s.profile().flatMap(SiteProfile::broadcast).orElse(null);
                if (broadcast != null) {
                    Device.address(broadcast, EthipTarget.DEFAULT_PORT);
                }
                return new UiServer.Info(s.profile().map(SiteProfile::name).orElse(null), broadcast,
                        s.originator().isPresent(), lock != null ? lock : s.readOnlyReason().orElse(null),
                        BuildInfo.load().cli());
            }
        }
    }

    private InetSocketAddress address() {
        if (listen == null) {
            return new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);
        }
        InetSocketAddress at = Device.address(listen, 8080);
        if (!at.getAddress().isLoopbackAddress()) {
            throw new CliException(ExitCode.USAGE, "--listen: the page listens on a loopback address only, "
                    + "such as 127.0.0.1:8080");
        }
        return at;
    }
}
