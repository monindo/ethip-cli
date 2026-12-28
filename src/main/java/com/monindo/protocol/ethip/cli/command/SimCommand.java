package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.snapshot.Snapshot;
import java.util.List;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Session;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Networks;
import com.monindo.protocol.ethip.cli.resolve.SharedAddresses;
import com.monindo.protocol.ethip.cli.resolve.TagList;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.server.EthipServer;
import com.monindo.protocol.ethip.server.IpNetwork;
import com.monindo.protocol.ethip.server.WritePolicy;
import com.monindo.protocol.ethip.server.logix.TagStore;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip sim}: be a Logix-like device that holds the tags of a tag list. */
@Command(name = "sim", description = "Simulate a device that holds the tags of a tag list, with value 0. Writes "
        + "are refused unless --allow-write names the client; then every tag is writable. Use it for tests, never "
        + "as a real controller.")
public final class SimCommand extends BaseCommand {

    /** Most elements of one tag of the simulator. */
    private static final int MAX_ELEMENTS = 10_000;

    @Option(names = "--tags", paramLabel = "FILE", description = "A tag list, CSV or JSON.")
    private Path file;

    @Option(names = "--from", paramLabel = "SNAPSHOT", description = "A snapshot: its tags and their values. Give "
            + "--tags or --from.")
    private Path from;

    @Option(names = "--bind", paramLabel = "ADDRESS", required = true, description = "The address to listen on, "
            + "host[:port], for example 127.0.0.1:44818.")
    private String bind;

    @Option(names = "--allow-write", paramLabel = "ADDRESS", description = "A client address or network, such as "
            + "192.0.2.0/24, that may write every tag; repeat it, at most 32 times. Default: every write is refused.")
    private List<String> allowWrite = new ArrayList<>();

    @Option(names = "--name", paramLabel = "NAME", defaultValue = "ethip-sim", description = "The product name.")
    private String name;

    @Option(names = "--accept-extra-data", description = "Accept a tag write that holds more octets than its values "
            + "declare, and ignore the rest. Some clients send such writes. Default: refuse them.")
    private boolean acceptExtraData;

    @Option(names = "--duration", paramLabel = "DURATION", description = "Stop after this time. Without it: until "
            + "Ctrl+C.")
    private String duration;

    /** Makes the command. */
    public SimCommand(Context context) {
        super(context, "sim");
    }

    @Override
    public java.util.List<com.monindo.protocol.ethip.cli.output.OutputFormat> outputs() {
        return java.util.List.of(com.monindo.protocol.ethip.cli.output.OutputFormat.TABLE);
    }

    @Override
    public String schema() {
        return null;
    }

    @Override
    public Integer call() {
        format();
        Session.Originator vendor = context.session().requireOriginator("sim (the identity of the simulated device)");
        Duration run = duration == null ? null : Durations.parse(duration).filter(d -> !d.isZero())
                .orElseThrow(() -> new CliException(ExitCode.USAGE, "--duration is a duration, for example 10m"));
        if ((file == null) == (from == null)) {
            throw new CliException(ExitCode.USAGE, "give --tags or --from");
        }
        Snapshot snapshot = from == null ? null : Snapshot.read(context.host().directory().resolve(from));
        TagList list = snapshot == null ? TagList.read(context.host().directory().resolve(file))
                : new TagList(snapshot.tags().stream()
                        .map(t -> new TagList.Entry(t.name(), t.type(), t.count())).toList(), List.of());
        if (!list.problems().isEmpty()) {
            list.problems().forEach(context::diagnostic);
            throw new CliException(ExitCode.USAGE, file + " has problems: run 'ethip tags check'");
        }
        List<IpNetwork> allowed = Networks.option("--allow-write", allowWrite,
                SharedAddresses.of(context.host()));
        List<IpNetwork> writers = context.session().readOnlyReason().isPresent() ? List.of() : allowed;
        InetSocketAddress address = Device.address(bind, 44818);
        TagStore store = new TagStore();
        int skipped = define(store, list);
        if (snapshot != null) {
            values(store, snapshot);
        }
        DeviceIdentity identity = new DeviceIdentity(vendor.vendorId(), 14, 1, 1, 0, 0, vendor.serial(), name, 3);
        try (EthipServer server = EthipServer.builder().bindAddress(address).identity(identity).tags(store)
                .policy(writers.isEmpty() ? WritePolicy.denyAll() : WritePolicy.builder().allowAllTags().build())
                .writeHandler(write -> CompletableFuture.completedFuture(
                        writers.stream().anyMatch(n -> n.contains(write.peer().getAddress()))))
                .ignoreDataAfterTagWrite(acceptExtraData)
                .anomalyReports(context.options().anomalyReports())
                .diagnostics(context::libraryEvent).build()) {
            server.start();
            InetSocketAddress at = server.address();
            context.println("listening on " + at.getAddress().getHostAddress() + ":" + at.getPort() + " with "
                    + store.tags().size() + " tags; " + (writers.isEmpty() ? "every write is refused"
                            : "writes are accepted from " + writers.size() + " network(s)") + ". Ctrl+C stops.");
            if (skipped > 0) {
                context.note("note: " + skipped + " structure tags and program tags are not simulated.");
            }
            CompletableFuture<Void> stop = new CompletableFuture<>();
            if (run != null) {
                stop.completeOnTimeout(null, run.toMillis(), TimeUnit.MILLISECONDS);
            }
            Runnable end = () -> stop.complete(null);
            context.host().stop().ifPresent(s -> s.listen(end));
            stop.join();
            context.host().stop().ifPresent(s -> s.forget(end));
        } catch (java.io.UncheckedIOException e) {
            IOException cause = e.getCause();
            throw new CliException(ExitCode.USAGE, "cannot listen on " + Text.oneLine(bind) + ": "
                    + cause.getMessage());
        }
        return ExitCode.SUCCESS.code();
    }

    /** Sets the values that a snapshot holds, for the tags that the simulator has. */
    private static void values(TagStore store, Snapshot snapshot) {
        for (Snapshot.Tag t : snapshot.tags()) {
            if (t.value() != null && t.count() == 1 && !t.type().equals("STRUCT") && !t.name().contains(":")) {
                store.set(t.name(), TagValue.of(Values.parse(String.valueOf(t.value()), Values.type(t.type()))));
            }
        }
    }

    /** Defines the tags that the simulator can hold; returns the number of the others. */
    static int define(TagStore store, TagList list) {
        int skipped = 0;
        for (TagList.Entry e : list.tags()) {
            if (e.type().equals("STRUCT") || e.name().contains(":")) {
                skipped++;
                continue;
            }
            CipType type = Values.type(e.type());
            if (e.count() > MAX_ELEMENTS) {
                throw new CliException(ExitCode.USAGE, "tag " + e.name() + ": at most " + MAX_ELEMENTS + " elements");
            }
            if (e.count() > 1) {
                store.define(e.name(), type, e.count());
            } else {
                store.define(e.name(), type);
            }
        }
        return skipped;
    }
}
