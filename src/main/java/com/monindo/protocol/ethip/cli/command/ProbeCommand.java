package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipException;
import com.monindo.protocol.ethip.CipPath;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.ConnectionClosedException;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.EthipTimeoutException;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.MalformedMessageException;
import com.monindo.protocol.ethip.ServiceCode;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Stop;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import com.monindo.protocol.ethip.client.AttributeResult;
import com.monindo.protocol.ethip.client.AttributeSpec;
import com.monindo.protocol.ethip.client.CipConnection;
import com.monindo.protocol.ethip.client.ConnectionOptions;
import com.monindo.protocol.ethip.client.DiscoveredDevice;
import com.monindo.protocol.ethip.client.IoConnection;
import com.monindo.protocol.ethip.client.IoListener;
import com.monindo.protocol.ethip.client.IoOptions;
import com.monindo.protocol.ethip.client.MessageChannel;
import com.monindo.protocol.ethip.client.ServiceReply;
import com.monindo.protocol.ethip.client.ServiceRequest;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip probe}: checks one device, changes nothing in it and writes a report. */
@Command(name = "probe", description = "Check one device and write a report. It changes no value and no "
        + "configuration. It opens connections for a short time and closes them. Use it on a test bench, not on an "
        + "installation in production. The report holds the address, the names and the values of the device. The "
        + "command sends it to nobody.")
public final class ProbeCommand extends DeviceCommand {

    private static final ClassId IDENTITY = new ClassId(1);
    private static final InstanceId ONE = new InstanceId(1);
    private static final Duration DISCOVERY = Duration.ofSeconds(1);
    private static final Duration IO_TIME = Duration.ofSeconds(3);
    private static final Duration STOP_LIMIT = Duration.ofSeconds(60);
    private static final int LARGE = ConnectionOptions.MAX_SIZE;
    private static final int MAX_NAMED = 20;

    @Option(names = "--tag", paramLabel = "NAME", description = "A tag to read, also when the device gives no tag "
            + "list. Can be repeated.")
    private List<String> tags = new ArrayList<>();

    @Option(names = "--pccc", paramLabel = "ADDRESS", description = "A data file address of an SLC 500, MicroLogix "
            + "or PLC-5 to read, for example N7:0 or ST9:0. Needs --originator. Can be repeated.")
    private List<String> pccc = new ArrayList<>();

    @Option(names = "--io", paramLabel = "TYPE:HEARTBEAT:INPUT:SIZE[:CONFIG]", description = "Receive I/O data for 3 seconds. "
            + "TYPE is input-only or listen-only; then the heartbeat point, the input point and its octets, for example "
            + "input-only:152:100:32. Some devices also need the configuration assembly instance, as a fifth part. It "
            + "sends no output data and no configuration data. Some devices stop the data of the owner when a listen-only "
            + "connection closes: do not use listen-only on a device that controls equipment. It asks for confirmation, "
            + "and --read-only refuses it. Needs --originator. Can be repeated.")
    private List<String> io = new ArrayList<>();

    @Option(names = "--rpi", paramLabel = "DURATION", defaultValue = "100ms", description = "With --io: the packet "
            + "interval, 1ms to 10s. For listen-only, give the interval of the connection that owns the data. Default: "
            + "${DEFAULT-VALUE}.")
    private String rpi;

    @Option(names = "--no-connections", description = "Open no connection: leave out the class 3 and I/O checks.")
    private boolean noConnections;

    @Option(names = "--file", paramLabel = "FILE", description = "The file of the report. Default: "
            + "probe-<date>-<id>.json in the working directory.")
    private Path file;

    /** Makes the command. */
    public ProbeCommand(Context context) {
        super(context, "probe");
    }

    @Override
    public String schema() {
        return "ethip-cli/probe/2";
    }

    /** One {@code --io} option. */
    private record Io(String text, IoOptions options, IoOptions multicast) {

        /** A listener joins the connection of another originator, and can disturb it. */
        boolean listenOnly() {
            return multicast == null;
        }
    }

    /** False when a listen-only connection has no line in the audit trail. */
    private boolean audited = true;

    @Override
    public Integer call() {
        format();
        List<DataRef.Tag> named = tags.stream().map(ProbeCommand::tag).toList();
        List<DataRef.Pccc> addresses = pccc.stream().map(ProbeCommand::address).toList();
        List<Io> connections = io.stream().map(this::io).toList();
        if (Math.max(named.size(), Math.max(addresses.size(), connections.size())) > MAX_NAMED) {
            throw new CliException(ExitCode.USAGE, "at most " + MAX_NAMED + " of each option");
        }
        if (noConnections && !connections.isEmpty()) {
            throw new CliException(ExitCode.USAGE, "--io and --no-connections do not go together");
        }
        Device device = device();
        confirmListeners(device, connections);
        try (ProbeRun run = new ProbeRun(context, "probe", device);
                Stop stop = new Stop(context, STOP_LIMIT, "stopping: closing the connections")) {
            stop.hold();
            run.setting("connections", !noConnections);
            return probe(run, stop, device, named, addresses, connections);
        }
    }

    /** Asks before anything is sent. The other checks need no question. */
    private void confirmListeners(Device device, List<Io> connections) {
        List<Change> plan = connections.stream().filter(Io::listenOnly).map(c -> listen(device, c)).toList();
        if (plan.isEmpty() || context.session().originator().isEmpty()) {
            return;
        }
        SafetyGate gate = new SafetyGate(context, "probe");
        gate.checkAllowed();
        if (context.options().dryRun()) {
            plan.forEach(c -> context.diagnostic("dry run: would " + SafetyGate.describe(c)));
            return;
        }
        context.diagnostic("warning: a listen-only connection can stop the data of the originator that owns it.");
        gate.confirm(plan);
        context.session().audit().open();
    }

    private static Change listen(Device device, Io c) {
        return new Change(device.toString(), "io-listen-only", c.text(), null, null);
    }

    static DataRef.Tag tag(String name) {
        if (DataRef.parse(name) instanceof DataRef.Tag t) {
            return t;
        }
        throw new CliException(ExitCode.USAGE, "--tag takes a tag name");
    }

    static DataRef.Pccc address(String name) {
        if (DataRef.parse(name) instanceof DataRef.Pccc p) {
            return p;
        }
        throw new CliException(ExitCode.USAGE, "this option takes a data file address, for example N7:0");
    }

    private Io io(String text) {
        String[] p = text.split(":", -1);
        Duration interval = IoCommand.Connection.duration(rpi, "--rpi", Duration.ofSeconds(10));
        try {
            if ((p.length == 4 || p.length == 5) && (p[0].equals("input-only") || p[0].equals("listen-only"))) {
                boolean listen = p[0].equals("listen-only");
                return new Io(text, options(p, false, interval), listen ? null : options(p, true, interval));
            }
        } catch (IllegalArgumentException e) {
            // reported below
        }
        throw new CliException(ExitCode.USAGE, "--io is TYPE:HEARTBEAT:INPUT:SIZE[:CONFIG], for example "
                + "input-only:152:100:32");
    }

    private static IoOptions options(String[] p, boolean multicast, Duration interval) {
        int heartbeat = Integer.parseInt(p[1]);
        int input = Integer.parseInt(p[2]);
        int size = Integer.parseInt(p[3]);
        IoOptions.Builder b = p[0].equals("listen-only") ? IoOptions.listenOnly(heartbeat, input, size)
                : IoOptions.inputOnly(heartbeat, input, size).multicast(multicast);
        if (p.length == 5) {
            // The path of the connection only: no configuration data goes out.
            b.configuration(Integer.parseInt(p[4]), CipData.empty());
        }
        return b.intervals(interval, interval).build();
    }

    private int probe(ProbeRun run, Stop stop, Device device, List<DataRef.Tag> named, List<DataRef.Pccc> addresses,
            List<Io> connections) {
        identity(run, device);
        List<Runnable> steps = new ArrayList<>();
        steps.add(() -> discovery(run, device));
        steps.add(() -> attributes(run, device));
        steps.add(() -> attributeList(run, device));
        steps.add(() -> run.check("multiple-service", "one answer for each request of a Multiple Service Packet",
                facts -> group(client().channel(device.target()))));
        ProbeTags data = new ProbeTags(run, stop, logix(device), named);
        steps.addAll(data.steps());
        boolean originator = context.session().originator().isPresent();
        String missing = "it needs your originator identity: give --originator vendor:serial";
        if (noConnections || !originator) {
            run.notRun("connections", noConnections ? "--no-connections is given" : missing);
        } else {
            steps.add(() -> connection(run, device, data, "connection", ConnectionOptions.defaults()));
            steps.add(() -> connection(run, device, data, "connection-large",
                    ConnectionOptions.defaults().withSize(LARGE)));
            steps.add(() -> keyed(run, device, data));
        }
        if (addresses.isEmpty()) {
            run.notRun("pccc", "name an address with --pccc");
        } else if (!originator) {
            run.notRun("pccc", missing);
        } else {
            addresses.forEach(a -> steps.addAll(ProbePccc.steps(run, client().pccc(device.target()), a.address())));
        }
        if (connections.isEmpty()) {
            run.notRun("io", "name the connection points with --io");
        } else if (!originator) {
            run.notRun("io", missing);
        } else {
            for (Io c : connections) {
                if (c.listenOnly() && context.options().dryRun()) {
                    run.notRun("io " + c.text(), "--dry-run is given");
                } else {
                    steps.add(() -> io(run, stop, device, c));
                }
            }
        }
        for (Runnable step : steps) {
            if (stop.requested()) {
                run.notRun("the other checks", "the run was stopped");
                break;
            }
            step.run();
        }
        Map<String, Object> report = run.document("ethip-probe/2", map("tags", data.values()));
        Path out = run.file(file);
        ProbeRun.write(out, report);
        emit(map("file", out.toString(), "report", report), run::table);
        run.end(out, "Nothing was sent.");
        if (!audited) {
            return ExitCode.INTERNAL.code();
        }
        return run.has(ProbeRun.FAIL) || run.has(ProbeRun.NO_ANSWER) ? ExitCode.PARTIAL.code()
                : ExitCode.SUCCESS.code();
    }

    // ---- identity and attributes

    /** The identity by the two ways. A device that answers neither ends the command. */
    private void identity(ProbeRun run, Device device) {
        DeviceIdentity[] found = new DeviceIdentity[2];
        EthipException[] silent = new EthipException[2];
        if (device.target().route().isEmpty()) {
            run.check("identity", "an answer to ListIdentity", facts -> {
                found[0] = ask(silent, 0, () -> await(client().identify(device.target())));
                return ProbeRun.pass(found[0].productName());
            });
        } else {
            run.notRun("identity", "ListIdentity does not go through a route");
        }
        run.check("identity-object", "Get_Attributes_All of the Identity object, equal to ListIdentity", facts -> {
            CipData d = ask(silent, 1, () -> await(client().getAllAttributes(device.target(), IDENTITY, ONE)));
            facts.put("octets", ProbeRun.text(d.hex()));
            found[1] = Identities.parse(d);
            DeviceIdentity a = found[0];
            DeviceIdentity b = found[1];
            // The status word and the state can change between the two requests.
            boolean same = a == null || a.vendorId() == b.vendorId() && a.deviceType() == b.deviceType()
                    && a.productCode() == b.productCode() && a.revisionMajor() == b.revisionMajor()
                    && a.revisionMinor() == b.revisionMinor() && a.serialNumber() == b.serialNumber()
                    && a.productName().equals(b.productName());
            return same ? ProbeRun.pass(b.productName()) : ProbeRun.fail("the two identities differ");
        });
        boolean direct = device.target().route().isEmpty();
        if (silent[1] != null && (!direct || silent[0] != null)) {
            throw silent[1];
        }
        run.identity(found[0] != null ? found[0] : found[1]);
    }

    /** Remembers that a request got no answer at all. */
    private static <T> T ask(EthipException[] silent, int index, java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (EthipTimeoutException | ConnectionClosedException e) {
            silent[index] = e;
            throw e;
        }
    }

    private void discovery(ProbeRun run, Device device) {
        if (!device.target().route().isEmpty()) {
            run.notRun("discovery", "discovery does not go through a route");
            return;
        }
        run.check("discovery", "an answer to ListIdentity over UDP, with the same serial number", facts -> {
            List<DiscoveredDevice> found = await(client().discover(device.target().address(), DISCOVERY));
            if (found.isEmpty()) {
                return ProbeRun.absent("no answer over UDP");
            }
            DeviceIdentity known = run.identity();
            return known == null || found.stream().anyMatch(d -> d.identity().serialNumber() == known.serialNumber())
                    ? ProbeRun.pass(found.size() + " answers") : ProbeRun.fail("another serial number");
        });
    }

    private CipData attribute(Device device, int cls, int attribute) {
        return await(client().getAttribute(device.target(), new ClassId(cls), ONE, new AttributeId(attribute)));
    }

    private void attributes(ProbeRun run, Device device) {
        attributes(run, device, "identity", 0x01, 1, 2, 3, 4, 5, 6, 7);
        attributes(run, device, "tcpip", 0xF5, 1, 2, 3, 5, 6);
        attributes(run, device, "ethernet-link", 0xF6, 1, 2, 3);
        run.check("missing-attribute", "a CIP error for an attribute that does not exist", facts -> {
            try {
                facts.put("octets", ProbeRun.text(attribute(device, 1, 99).hex()));
                return ProbeRun.fail("the device gives a value for attribute 99 of the Identity object");
            } catch (CipException e) {
                return ProbeRun.pass(ProbeRun.reason(e));
            }
        });
    }

    private void attributes(ProbeRun run, Device device, String object, int cls, int... attributes) {
        run.check("attributes-" + object, "single reads, equal to Get_Attributes_All", facts -> {
            Map<Integer, CipData> values = new LinkedHashMap<>();
            for (int a : attributes) {
                try {
                    CipData d = attribute(device, cls, a);
                    values.put(a, d);
                    facts.put("attribute" + a, ProbeRun.text(d.hex()));
                } catch (CipException e) {
                    facts.put("attribute" + a, ProbeRun.reason(e));
                }
            }
            if (values.isEmpty()) {
                return ProbeRun.absent("no attribute can be read");
            }
            String detail = values.size() + " of " + attributes.length + " attributes";
            String all;
            try {
                all = await(client().getAllAttributes(device.target(), new ClassId(cls), ONE)).hex();
                facts.put("all", ProbeRun.text(all));
            } catch (CipException e) {
                facts.put("all", ProbeRun.reason(e));
                return ProbeRun.pass(detail);
            }
            // Attribute 5 of the Identity object is the status: it can change. The other objects have more
            // attributes in between, or values that move.
            if (cls == 1 && List.of(1, 2, 3, 4).stream().allMatch(values::containsKey)) {
                StringBuilder first = new StringBuilder();
                List.of(1, 2, 3, 4).forEach(a -> first.append(values.get(a).hex()));
                if (!all.startsWith(first.toString())) {
                    return ProbeRun.fail("the single reads and Get_Attributes_All differ");
                }
            }
            return ProbeRun.pass(detail);
        });
    }

    private void attributeList(ProbeRun run, Device device) {
        run.check("get-attribute-list", "one status for each attribute, and the values of the single reads", facts -> {
            List<AttributeSpec> specs = List.of(new AttributeSpec(new AttributeId(1), 2),
                    new AttributeSpec(new AttributeId(2), 2), new AttributeSpec(new AttributeId(99), 2));
            List<AttributeResult> results;
            try {
                results = await(client().getAttributeList(device.target(), IDENTITY, ONE, specs));
            } catch (MalformedMessageException e) {
                facts.put("octets", ProbeRun.text(rawList(device).hex()));
                return ProbeRun.fail(ProbeRun.reason(e) + "; the octets are in the report");
            }
            for (AttributeResult r : results) {
                int a = (int) r.attribute().value();
                facts.put("attribute" + a, r.status() == 0 ? r.value().hex() : "status 0x"
                        + Integer.toHexString(r.status()));
                if (a != 99 && r.status() == 0 && !r.value().equals(attribute(device, 1, a))) {
                    return ProbeRun.fail("attribute " + a + " differs from its single read");
                }
            }
            return results.get(2).status() == 0 ? ProbeRun.fail("no error for an attribute that does not exist")
                    : ProbeRun.pass("");
        });
    }

    /** The same request, without a decoder: the octets show the layout. */
    private CipData rawList(Device device) {
        ServiceReply reply = await(client().send(device.target(), new ServiceRequest(ServiceCode.GET_ATTRIBUTE_LIST,
                CipPath.of(IDENTITY, ONE), CipData.of(new byte[] {3, 0, 1, 0, 2, 0, 99, 0}))));
        return reply.data();
    }

    private static ServiceRequest read(int attribute) {
        return new ServiceRequest(ServiceCode.GET_ATTRIBUTE_SINGLE,
                CipPath.of(IDENTITY, ONE, new AttributeId(attribute)), CipData.empty());
    }

    private static ProbeRun.Result group(MessageChannel channel) {
        List<ServiceReply> replies = await(channel.sendAll(List.of(read(1), read(3))));
        for (ServiceReply r : replies) {
            r.requireSuccess();
        }
        return ProbeRun.pass(replies.size() + " answers in one packet");
    }

    // ---- connections

    private void keyed(ProbeRun run, Device device, ProbeTags data) {
        DeviceIdentity i = run.identity();
        if (i == null || i.revisionMajor() > 127) {
            run.notRun("connection-key", "the identity gives no electronic key");
            return;
        }
        connection(run, device, data, "connection-key",
                ConnectionOptions.defaults().withKey(CipPath.ElectronicKey.of(i)));
    }

    private void connection(ProbeRun run, Device device, ProbeTags data, String name, ConnectionOptions options) {
        AtomicReference<CipConnection> open = new AtomicReference<>();
        try {
            run.check(name, "a class 3 connection that carries reads", facts -> {
                CipConnection c = await(client().openConnection(device.target(), options));
                open.set(c);
                facts.put("sizeAsked", options.size());
                facts.put("size", c.size());
                facts.put("maxRequestOctets", c.maxRequestOctets());
                String detail = c.size() + " octets";
                // Each one alone: a device can answer one kind of request and not another.
                Map<String, java.util.function.Consumer<CipConnection>> requests = new LinkedHashMap<>();
                requests.put("attributeRead", x -> await(x.send(read(1))).requireSuccess());
                requests.put("multipleService", ProbeCommand::group);
                if (data.hasSample()) {
                    requests.put("tagRead", x -> data.over(client().logix(x)));
                }
                ProbeRun.Result worst = null;
                for (var r : requests.entrySet()) {
                    try {
                        if (open.get() == null) {
                            open.set(await(client().openConnection(device.target(), options)));
                        }
                        r.getValue().accept(open.get());
                        facts.put(r.getKey(), "ok");
                    } catch (EthipException e) {
                        facts.put(r.getKey(), ProbeRun.reason(e));
                        if (ProbeRun.isLost(e)) {
                            // A lost answer ends the TCP connection, and the CIP connection with it.
                            open.set(null);
                        }
                        if (!ProbeRun.isAbsent(e) && worst == null) {
                            worst = ProbeRun.fail(detail + "; " + r.getKey() + ": " + ProbeRun.reason(e));
                        }
                    }
                }
                if (worst != null) {
                    return worst;
                }
                return c.size() == options.size() ? ProbeRun.pass(detail)
                        : ProbeRun.variant(detail + ": the device has no Large_Forward_Open");
            });
        } finally {
            if (open.get() != null) {
                run.check(name + "-close", "an answer to Forward_Close", facts -> {
                    await(open.get().closeAsync());
                    return ProbeRun.pass("");
                });
            }
        }
    }

    private void io(ProbeRun run, Stop stop, Device device, Io c) {
        ProbeRun.Result first = io(run, stop, device, "io " + c.text(), c.options(), false,
                c.listenOnly() ? listen(device, c) : null);
        if (first.outcome().equals(ProbeRun.FAIL) && c.multicast() != null && !stop.requested()) {
            io(run, stop, device, "io " + c.text() + " multicast", c.multicast(), true, null);
        }
    }

    /** Opens a listen-only connection through the safety gate. */
    private void audited(Change change, Runnable request) {
        try {
            new SafetyGate(context, "probe").send(change, c -> request.run());
        } catch (CliException e) {
            context.diagnostic("warning: " + e.getMessage());
            audited = false;
        }
    }

    private ProbeRun.Result io(ProbeRun run, Stop stop, Device device, String name, IoOptions options,
            boolean second, Change change) {
        AtomicReference<IoConnection> open = new AtomicReference<>();
        AtomicReference<String> ended = new AtomicReference<>();
        AtomicInteger changes = new AtomicInteger();
        IoListener listener = new IoListener() {
            @Override
            public void inputChanged(CipData input, boolean running) {
                changes.incrementAndGet();
            }

            @Override
            public void ended(String reason) {
                ended.set(reason);
            }
        };
        try {
            return run.check(name, "input data from the device; the command sends heartbeats only", facts -> {
                Runnable request = () -> open.set(await(client().openIo(device.target(), options, listener)));
                if (change == null) {
                    request.run();
                } else {
                    audited(change, request);
                }
                IoConnection c = open.get();
                if (c == null) {
                    return ProbeRun.fail("the audit trail cannot be written");
                }
                stop.pause(IO_TIME);
                facts.put("inputIntervalMs", c.inputInterval().toMillis());
                facts.put("outputIntervalMs", c.outputInterval().toMillis());
                facts.put("multicast", c.multicast());
                facts.put("changes", changes.get());
                facts.put("input", c.input().map(d -> ProbeRun.text(d.hex())).orElse(null));
                if (ended.get() != null) {
                    return ProbeRun.fail("the connection ended: " + ended.get());
                }
                if (c.input().isEmpty()) {
                    return ProbeRun.fail("the device sent no input data");
                }
                String detail = c.input().get().length() + " octets";
                return second ? ProbeRun.variant(detail + ": the device accepts multicast only")
                        : ProbeRun.pass(detail);
            });
        } finally {
            if (open.get() != null) {
                run.check(name + " close", "an answer to Forward_Close", facts -> {
                    if (ended.get() != null) {
                        return ProbeRun.absent("the connection had already ended");
                    }
                    await(open.get().closeAsync());
                    return ProbeRun.pass("");
                });
            }
        }
    }
}
