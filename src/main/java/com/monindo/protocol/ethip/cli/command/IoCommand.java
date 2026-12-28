package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Stop;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import com.monindo.protocol.ethip.client.IoConnection;
import com.monindo.protocol.ethip.client.IoListener;
import com.monindo.protocol.ethip.client.IoOptions;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip io}: class 1 connections with a device. */
@Command(name = "io", description = "Open a class 1 I/O connection: receive the input data, or also send output data.",
        synopsisSubcommandLabel = "COMMAND")
public final class IoCommand implements Callable<Integer> {

    @picocli.CommandLine.Spec
    private picocli.CommandLine.Model.CommandSpec spec;

    @picocli.CommandLine.Mixin
    private HelpOption help;

    /** Makes the command. */
    public IoCommand() {
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getErr());
        return ExitCode.USAGE.code();
    }

    /** What both I/O commands share. */
    abstract static class Connection extends DeviceCommand {

        /** Longest run of one command. */
        private static final Duration LONGEST = Duration.ofHours(1);
        /** How often the command looks at the end of its duration and of the connection. */
        private static final Duration LOOK = Duration.ofMillis(100);
        private static final Duration STOP_LIMIT = Duration.ofSeconds(10);

        @Option(names = "--input", paramLabel = "POINT:SIZE", required = true, description = "The connection point "
                + "and the octets of the data that the device sends, for example 100:32.")
        private String input;

        @Option(names = "--rpi", paramLabel = "DURATION", defaultValue = "100ms", description = "The packet "
                + "interval, 1ms to 10s. Default: ${DEFAULT-VALUE}.")
        private String rpi;

        @Option(names = "--duration", paramLabel = "DURATION", defaultValue = "10s", description = "How long, at "
                + "most 1h. Default: ${DEFAULT-VALUE}.")
        private String duration;

        @Option(names = "--config", paramLabel = "N", description = "The configuration assembly instance.")
        private Integer configuration;

        private final String command;

        Connection(Context context, String command) {
            super(context, command);
            this.command = command;
        }

        @Override
        public List<OutputFormat> outputs() {
            return TABLE_JSON;
        }

        /** The options of the connection, from the input point and size. */
        abstract IoOptions.Builder options(int inputPoint, int inputSize);

        /** What happens once the connection is open. */
        abstract void opened(IoConnection io);

        /** The change that the confirmation shows. */
        abstract Change change(Device device);

        static int[] pair(String text, String option) {
            String[] p = text.split(":", -1);
            try {
                if (p.length == 2) {
                    return new int[] {Integer.parseInt(p[0]), Integer.parseInt(p[1])};
                }
            } catch (NumberFormatException e) {
                // reported below
            }
            throw new CliException(ExitCode.USAGE, option + " is POINT:SIZE, for example 100:32");
        }

        static Duration duration(String text, String option, Duration max) {
            return Durations.parse(text).filter(d -> !d.isZero() && d.compareTo(max) <= 0).orElseThrow(
                    () -> new CliException(ExitCode.USAGE, option + " is a duration up to " + Durations.format(max)));
        }

        String inputText() {
            return input;
        }

        @Override
        public Integer call() {
            format();
            Duration run = duration(duration, "--duration", LONGEST);
            Duration interval = duration(rpi, "--rpi", Duration.ofSeconds(10));
            int[] in = pair(input, "--input");
            IoOptions options;
            try {
                IoOptions.Builder b = options(in[0], in[1]).intervals(interval, interval);
                if (configuration != null) {
                    b.configuration(configuration, CipData.empty());
                }
                options = b.build();
            } catch (IllegalArgumentException e) {
                throw new CliException(ExitCode.USAGE, e.getMessage());
            }
            context.session().requireOriginator("an I/O connection");
            SafetyGate gate = new SafetyGate(context, command);
            gate.checkAllowed();
            Device device = device();
            CountDownLatch ended = new CountDownLatch(1);
            AtomicReference<String> reason = new AtomicReference<>();
            AtomicInteger changes = new AtomicInteger();
            // The command closes the connection at the end of its duration: that end is not a failure.
            AtomicBoolean closing = new AtomicBoolean();
            IoListener listener = new IoListener() {
                @Override
                public void inputChanged(CipData data, boolean running) {
                    changes.incrementAndGet();
                    print(data, running);
                }

                @Override
                public void ended(String why) {
                    if (!closing.get()) {
                        reason.set(why);
                        ended.countDown();
                    }
                }
            };
            boolean sent = gate.apply(List.of(change(device)), c -> {
                // Ctrl+C closes the connection first: the device does not wait for its timeout.
                try (Stop stop = new Stop(context, STOP_LIMIT, "stopping: closing the connection")) {
                    stop.hold();
                    if (stop.requested()) {
                        return;
                    }
                    try (IoConnection io = await(client().openIo(device.target(), options, listener))) {
                        opened(io);
                        long end = System.nanoTime() + run.toNanos();
                        boolean open = true;
                        while (open && System.nanoTime() < end) {
                            open = !stop.pause(LOOK) && ended.getCount() > 0;
                        }
                        closing.set(true);
                    }
                }
            });
            if (reason.get() != null) {
                context.diagnostic("the connection ended: " + reason.get());
                return ExitCode.DEVICE_ERROR.code();
            }
            if (sent && changes.get() == 0) {
                context.note("note: the device sent no input data.");
            }
            return ExitCode.SUCCESS.code();
        }

        private synchronized void print(CipData data, boolean running) {
            if (format() == OutputFormat.JSON) {
                context.println(Json.write(map("schema", schema(), "time",
                        context.host().clock().instant().toString(), "run", running, "input", data.hex()), false));
            } else {
                context.println(context.host().clock().instant() + "  " + (running ? "run " : "idle") + "  "
                        + data.hex());
            }
        }
    }

    /** {@code ethip io listen}. */
    @Command(name = "listen", description = "Receive the input data of a device. It sends heartbeats only, but it "
            + "uses a connection of the device, so it asks for confirmation.")
    public static final class Listen extends Connection {

        @Option(names = "--heartbeat", paramLabel = "POINT", required = true, description = "The heartbeat "
                + "connection point of the device, for input only connections.")
        private int heartbeat;

        @Option(names = "--listen-only", description = "Join a multicast connection that another originator owns.")
        private boolean listenOnly;

        /** Makes the command. */
        public Listen(Context context) {
            super(context, "io listen");
        }

        @Override
        IoOptions.Builder options(int inputPoint, int inputSize) {
            return listenOnly ? IoOptions.listenOnly(heartbeat, inputPoint, inputSize)
                    : IoOptions.inputOnly(heartbeat, inputPoint, inputSize);
        }

        @Override
        void opened(IoConnection io) {
            // Nothing to send.
        }

        @Override
        Change change(Device device) {
            return new Change(device.toString(), listenOnly ? "io-listen-only" : "io-input-only", inputText(), null,
                    null);
        }
    }

    /** {@code ethip io run}. */
    @Command(name = "run", description = "Own the outputs of a device: send output data and receive input data. "
            + "Without --run the device gets the data in idle and does not apply it.")
    public static final class Run extends Connection {

        @Option(names = "--outputs", paramLabel = "POINT:SIZE", required = true, description = "The connection point "
                + "and the octets of the data to send.")
        private String output;

        @Option(names = "--data", paramLabel = "OCTETS", description = "The output data, hexadecimal. Default: "
                + "zeros.")
        private String data;

        @Option(names = "--run", description = "Send in run mode: the device applies the outputs.")
        private boolean run;

        /** Makes the command. */
        public Run(Context context) {
            super(context, "io run");
        }

        private CipData data() {
            int size = pair(output, "--outputs")[1];
            if (data == null) {
                return CipData.of(new byte[Math.max(0, Math.min(size, IoOptions.MAX_DATA_OCTETS))]);
            }
            CipData d = Values.hex(data);
            if (d.length() != size) {
                throw new CliException(ExitCode.USAGE, "--data has " + d.length() + " octets, --outputs says " + size);
            }
            return d;
        }

        @Override
        IoOptions.Builder options(int inputPoint, int inputSize) {
            int[] out = pair(output, "--outputs");
            data();
            return IoOptions.exclusiveOwner(out[0], out[1], inputPoint, inputSize);
        }

        @Override
        void opened(IoConnection io) {
            io.output(data());
            io.run(run);
        }

        @Override
        Change change(Device device) {
            return new Change(device.toString(), run ? "io-run" : "io-idle", output, null, data().hex());
        }
    }
}
