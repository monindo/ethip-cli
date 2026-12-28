package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.HangUp;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.http.MetricsEndpoint;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Networks;
import com.monindo.protocol.ethip.cli.resolve.SharedAddresses;
import com.monindo.protocol.ethip.cli.safety.AuditTrail;
import com.monindo.protocol.ethip.cli.serve.ConfigWatch;
import com.monindo.protocol.ethip.cli.serve.Serve;
import com.monindo.protocol.ethip.cli.serve.ServeConfig;
import com.monindo.protocol.ethip.cli.serve.ServeConfigReader;
import com.monindo.protocol.ethip.cli.serve.StdinLines;
import com.monindo.protocol.ethip.server.IpNetwork;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip serve}: be the device that a configuration file describes. */
@Command(name = "serve", description = "Be a device with the tags and assemblies of a configuration file, their "
        + "values from scripts, files, HTTP, standard input or generators.")
public final class ServeCommand extends BaseCommand {

    @Parameters(index = "0", paramLabel = "FILE", description = "The configuration file, YAML.")
    private Path file;

    @Option(names = "--check", description = "Check the file and run each source once; open no socket.")
    private boolean check;

    @Option(names = "--watch-config", description = "Reload the file when it changes. SIGHUP also reloads.")
    private boolean watch;

    @Option(names = "--metrics", paramLabel = "ADDRESS:PORT", description = "Serve metrics on this address, without "
            + "authentication.")
    private String metrics;

    @Option(names = "--metrics-allow-from", paramLabel = "ADDRESS", description = "A client address or network, "
            + "such as 192.0.2.0/24, that may read the metrics; repeat it, at most 32 times. Needed when --metrics "
            + "is not a loopback address. This computer may always read them.")
    private List<String> metricsAllowFrom = new ArrayList<>();

    @Option(names = "--duration", paramLabel = "DURATION", description = "Stop after this time. Without it: until "
            + "Ctrl+C.")
    private String duration;

    private volatile Serve running;
    /** One for the run: a reload keeps it. */
    private final StdinLines input;

    /** Makes the command. */
    public ServeCommand(Context context) {
        super(context, "serve");
        this.input = new StdinLines(context.host().stdin());
    }

    @Override
    public List<OutputFormat> outputs() {
        return TABLE_JSON;
    }

    @Override
    public Integer call() {
        format();
        Path path = context.host().directory().resolve(file);
        SharedAddresses shared = SharedAddresses.of(context.host());
        ServeConfig config = ServeConfigReader.read(path, shared);
        InetSocketAddress metricsAt = metrics == null ? null : Device.address(metrics, 9464);
        List<IpNetwork> readers = Networks.option("--metrics-allow-from", metricsAllowFrom, shared);
        if (metricsAt == null && !readers.isEmpty()) {
            throw new CliException(ExitCode.USAGE, "--metrics-allow-from goes with --metrics");
        }
        if (metricsAt != null && readers.isEmpty() && !metricsAt.getAddress().isLoopbackAddress()) {
            throw new CliException(ExitCode.USAGE, "--metrics: an address that is not loopback needs "
                    + "--metrics-allow-from, because the metrics have no authentication");
        }
        boolean readOnly = context.session().readOnlyReason().isPresent();
        if (check) {
            try (Serve serve = serve(config, readOnly)) {
                List<String> failed = serve.check();
                emitTable(map("file", file.toString(), "tags", serve.tagCount(), "assemblies", serve.assemblyCount(),
                        "failedSources", failed), new Table("TAGS", "ASSEMBLIES", "FAILED SOURCES")
                                .row(serve.tagCount(), serve.assemblyCount(), String.join(" ", failed)));
                return failed.isEmpty() ? ExitCode.SUCCESS.code() : ExitCode.PARTIAL.code();
            }
        }
        Duration run = duration == null ? null : Durations.parse(duration).filter(d -> !d.isZero())
                .orElseThrow(() -> new CliException(ExitCode.USAGE, "--duration is a duration, for example 10m"));
        AuditTrail audit = context.session().audit();
        audit.open();
        run(path, config, readOnly, run, metricsAt, readers);
        return ExitCode.SUCCESS.code();
    }

    private void run(Path path, ServeConfig first, boolean readOnly, Duration run, InetSocketAddress metricsAt,
            List<IpNetwork> readers) {
        Semaphore reload = new Semaphore(0);
        Runnable ask = reload::release;
        ServeConfig config = first;
        running = started(config, readOnly);
        MetricsEndpoint endpoint = null;
        ConfigWatch watcher = null;
        try {
            if (metricsAt != null) {
                try {
                    endpoint = MetricsEndpoint.start(metricsAt, readers, () -> running.metrics());
                } catch (IOException e) {
                    throw new CliException(ExitCode.USAGE, "cannot serve metrics on " + Text.oneLine(metrics) + ": "
                            + e.getMessage());
                }
            }
            if (context.host().stop().isPresent()) {
                // A job of the web page: the signals belong to the process.
                context.host().stop().get().listen(ask);
            } else {
                HangUp.handle(ask);
            }
            if (watch) {
                watcher = ConfigWatch.start(path, ask);
            }
            long end = run == null ? Long.MAX_VALUE : System.nanoTime() + run.toNanos();
            while (System.nanoTime() < end && !context.stopRequested()) {
                if (reload.tryAcquire(Math.max(1, end - System.nanoTime()), TimeUnit.NANOSECONDS)) {
                    reload.drainPermits();
                    if (!context.stopRequested()) {
                        config = reloaded(path, config, readOnly);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            context.host().stop().ifPresent(s -> s.forget(ask));
            if (watcher != null) {
                watcher.close();
            }
            if (endpoint != null) {
                endpoint.close();
            }
            running.close();
        }
    }

    /** Starts the new configuration; on any error the old one stays. Clients connect again. */
    private ServeConfig reloaded(Path path, ServeConfig old, boolean readOnly) {
        ServeConfig next;
        try {
            next = ServeConfigReader.read(path, SharedAddresses.of(context.host()));
        } catch (CliException e) {
            context.diagnostic("reload refused, the old configuration stays: " + e.getMessage());
            return old;
        }
        running.close();
        try {
            running = started(next, readOnly);
            return next;
        } catch (CliException | IllegalArgumentException | IllegalStateException e) {
            context.diagnostic("reload failed, the old configuration stays: "
                    + Text.oneLine(String.valueOf(e.getMessage())));
            running = started(old, readOnly);
            return old;
        }
    }

    private Serve serve(ServeConfig config, boolean readOnly) {
        AuditTrail audit = context.session().audit();
        Object lock = new Object();
        return new Serve(config, context.host().environment(), readOnly, new Serve.Sinks(context::println,
                context::note, context::libraryEvent, line -> {
                    synchronized (lock) {
                        try {
                            audit.record(line);
                        } catch (IOException e) {
                            context.diagnostic("the audit trail cannot be written: " + Text.oneLine(e.getMessage()));
                        }
                    }
                }));
    }

    private Serve started(ServeConfig config, boolean readOnly) {
        Serve serve = serve(config, readOnly);
        boolean ok = false;
        try {
            serve.start(input);
            ok = true;
        } catch (UncheckedIOException e) {
            throw new CliException(ExitCode.USAGE, "cannot listen on " + config.bind() + ": "
                    + e.getCause().getMessage());
        } finally {
            if (!ok) {
                serve.close();
            }
        }
        InetSocketAddress at = serve.address();
        context.println("listening on " + at.getAddress().getHostAddress() + ":" + at.getPort() + " with "
                + serve.tagCount() + " tags and " + serve.assemblyCount() + " assemblies; "
                + (serve.writers().isEmpty() ? "every write is refused" : "writes are accepted from "
                        + config.allowFrom().size() + " network(s)") + ". Ctrl+C stops.");
        return serve;
    }
}
