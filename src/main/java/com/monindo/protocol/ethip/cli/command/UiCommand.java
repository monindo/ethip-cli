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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip ui}: work with devices in a web browser on this computer. */
@Command(name = "ui", description = "Work with devices in a web browser on this computer: every command of ethip has "
        + "its place in the page, and each change asks for a confirmation there. Listens on a loopback address only. "
        + "Runs until Ctrl+C or until Quit in the page.")
public final class UiCommand extends BaseCommand {

    private static final int MAX_CONFIGURATIONS = 32;

    @Option(names = "--listen", paramLabel = "ADDRESS:PORT", description = "The loopback address and the TCP port "
            + "of the page. Default: 127.0.0.1 and a free port. Other computers cannot connect.")
    private String listen;

    @Option(names = "--duration", paramLabel = "DURATION", description = "Stop after this time. Default: run until "
            + "Ctrl+C.")
    private String duration;

    @Option(names = "--idle", paramLabel = "DURATION", description = "Stop by itself after this time without an open "
            + "page, 10s to 30d. A task that runs is never stopped. Default: no limit.")
    private String idle;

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
        Duration unused = idle == null ? null : Durations.parse(idle).filter(d -> Durations.within(d,
                Duration.ofSeconds(10), Duration.ofDays(30))).orElseThrow(() -> new CliException(ExitCode.USAGE,
                        "--idle is a duration from 10s to 30d"));
        InetSocketAddress address = address();
        RootCommand o = context.options();
        Settings settings = new Settings(startSite(), o.broadcast(), o.originator(), o.timeout(), o.anomalyReports());
        if (configurations.size() > MAX_CONFIGURATIONS) {
            throw new CliException(ExitCode.USAGE, "--serve-config: at most " + MAX_CONFIGURATIONS + " files");
        }
        for (Path c : configurations) {
            if (!Files.isRegularFile(context.host().directory().resolve(c))) {
                throw new CliException(ExitCode.USAGE, "--serve-config: there is no file "
                        + Text.oneLine(c.toString()));
            }
        }
        CountDownLatch quit = new CountDownLatch(1);
        AtomicReference<Browser> browser = new AtomicReference<>();
        UiServer.Session session = new UiServer.Session(context.host().clock(), context::trace, () -> done(browser),
                context.session().dirs().state(), configurations.stream().map(Path::toString).toList(),
                quit::countDown);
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
                untilTheEnd(server, quit, run, unused);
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

    /** The site of the start: the option, the variable or the default site. Without one, the page asks. */
    private String startSite() {
        String given = context.options().site();
        return given != null ? given : context.session().profile().map(SiteProfile::name).orElse(null);
    }

    /** Waits for Quit, for the end of the duration, or for the time without a page. */
    private void untilTheEnd(UiServer server, CountDownLatch quit, Duration run, Duration unused)
            throws InterruptedException {
        long start = System.nanoTime();
        while (true) {
            long left = run == null ? Long.MAX_VALUE : run.toNanos() - (System.nanoTime() - start);
            if (left <= 0) {
                context.trace("the duration is over");
                return;
            }
            if (quit.await(Math.min(left, TimeUnit.SECONDS.toNanos(1)), TimeUnit.NANOSECONDS)) {
                context.trace("the page asked for the end");
                return;
            }
            if (unused != null && server.idle().compareTo(unused) >= 0) {
                context.note("ui: no page is open for " + Durations.format(unused) + ": stopped.");
                return;
            }
        }
    }

    /** Lets the jobs end, and names the reports that a person still needs. */
    private void end(UiServer server) {
        if (server.changing()) {
            context.note("ui: a task that can change a device runs: waiting for its end.");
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

        /** A read-only lock of the start is for each site of the run. The lock of a profile is for its site. */
        Commands(Context context) {
            this(context, context.session().runLock().orElse(null));
        }

        private Host host() {
            return context.host().withLock(lock);
        }

        @Override
        public int run(UiServer.Run r, Writer out, Writer err) {
            List<String> all = new ArrayList<>(r.globals());
            all.addAll(r.args());
            // Not as an option: 'site set' would write the lock into the profile.
            Host host = host().forPage(r.confirmer(), r.stop(), r.progress());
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
            // Before the choice of a site, there is none: also not the default site of another program.
            Settings asked = settings.site() != null ? settings : new Settings("", settings.broadcast(),
                    settings.originator(), settings.timeout(), settings.anomalyReports());
            // As the command line of the run: a value never names a file of arguments.
            new CommandLine(root).setExpandAtFiles(false).parseArgs(asked.globals().toArray(String[]::new));
            try (Context c = new Context(Writer.nullWriter(), Writer.nullWriter(), false, root, host())) {
                Session s = c.session();
                s.timeout();
                String broadcast = settings.broadcast() != null ? settings.broadcast()
                        : s.profile().flatMap(SiteProfile::broadcast).orElse(null);
                if (broadcast != null) {
                    Device.address(broadcast, EthipTarget.DEFAULT_PORT);
                }
                return new UiServer.Info(s.profile().map(SiteProfile::name).orElse(null), broadcast,
                        s.originator().isPresent(), s.readOnlyReason().orElse(null),
                        BuildInfo.load().cli(), s.profile().filter(SiteProfile::readOnly).isPresent(),
                        s.profile().map(Commands::facts).orElse(null), otherSite(s));
            }
        }

        private boolean otherSite(Session s) {
            return context.host().env("ETHIP_SITE").isPresent() || s.profiles().defaultName().isPresent();
        }

        private static Map<String, Object> facts(SiteProfile p) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("description", p.description().orElse(null));
            m.put("broadcast", p.broadcast().orElse(null));
            m.put("originator", p.originator().orElse(null));
            m.put("timeout", p.timeout().orElse(null));
            m.put("readOnly", p.readOnly());
            m.put("devices", new TreeMap<>(p.devices()));
            return m;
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
