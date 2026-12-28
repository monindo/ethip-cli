package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipPath;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.ServiceCode;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Stop;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import com.monindo.protocol.ethip.client.EthipClient;
import com.monindo.protocol.ethip.client.IoConnection;
import com.monindo.protocol.ethip.client.IoListener;
import com.monindo.protocol.ethip.client.IoOptions;
import com.monindo.protocol.ethip.client.ServiceRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import picocli.CommandLine.Option;

/** The actions of {@code probe-write} that disturb a device. Each one has its own option, and nothing puts it back. */
final class ProbeActions {

    private static final Duration IO_TIME = Duration.ofSeconds(2);
    private static final Duration RPI = Duration.ofMillis(100);
    private static final Duration POLL = Duration.ofSeconds(1);
    /** A device that still answers after this time did not go away. */
    private static final int STAYS = 10;
    /** How many times the run looks for the device after a reset. */
    private static final int LOOKS = 60;
    private static final String NO_AUDIT = "the audit trail cannot be written";

    @Option(names = "--outputs", paramLabel = "POINT:SIZE", description = "Own the outputs of the device for some "
            + "seconds: the connection point and the octets of the outputs, for example 150:32. The device gets zeros "
            + "in idle. Needs --input and --originator.")
    private String outputs;

    @Option(names = "--input", paramLabel = "POINT:SIZE", description = "With --outputs: the connection point and "
            + "the octets of the data that the device sends, for example 100:32.")
    private String input;

    @Option(names = "--config", paramLabel = "N", description = "With --outputs: the configuration assembly instance. "
            + "The command sends no configuration data.")
    private Integer configuration;

    @Option(names = "--data", paramLabel = "OCTETS", description = "With --outputs: also send these octets in run, "
            + "hexadecimal. The device applies them: equipment can move.")
    private String data;

    @Option(names = "--reset", description = "Restart the device at the end (Reset service, type 0), and wait until it "
            + "answers again. The process that it controls stops.")
    private boolean reset;

    private Optional<IoOptions> options = Optional.empty();
    /** The outputs in run, when the user gives them. */
    private Optional<CipData> octets = Optional.empty();
    private boolean audited = true;

    /** Checks the options, before a request goes out. */
    void check(Context context) {
        if (outputs == null) {
            if (input != null || configuration != null || data != null) {
                throw new CliException(ExitCode.USAGE, "--input, --config and --data need --outputs");
            }
            return;
        }
        if (input == null) {
            throw new CliException(ExitCode.USAGE, "--outputs needs --input");
        }
        int[] out = IoCommand.Connection.pair(outputs, "--outputs");
        int[] in = IoCommand.Connection.pair(input, "--input");
        try {
            IoOptions.Builder b = IoOptions.exclusiveOwner(out[0], out[1], in[0], in[1]).intervals(RPI, RPI);
            if (configuration != null) {
                b.configuration(configuration, CipData.empty());
            }
            options = Optional.of(b.build());
        } catch (IllegalArgumentException e) {
            throw new CliException(ExitCode.USAGE, e.getMessage());
        }
        if (data != null) {
            CipData given = Values.hex(data);
            if (given.length() != out[1]) {
                throw new CliException(ExitCode.USAGE, "--data has " + given.length() + " octets, --outputs says "
                        + out[1]);
            }
            octets = Optional.of(given);
        }
        context.session().requireOriginator("an I/O connection");
    }

    /** Whether the user asked for an action. */
    boolean any() {
        return outputs != null || reset;
    }

    /** What the user confirms. */
    List<Change> changes(Device device) {
        List<Change> out = new ArrayList<>();
        if (outputs != null) {
            out.add(idle(device));
            if (octets.isPresent()) {
                out.add(run(device));
            }
        }
        if (reset) {
            out.add(reset(device));
        }
        return out;
    }

    /** What the user must know before the confirmation. */
    void warn(Context context) {
        if (outputs != null) {
            context.diagnostic("warning: the command takes the outputs of the device" + (octets.isEmpty() ? " in idle"
                    : " and drives them") + ". After the end, they go to the state that the device is configured for.");
        }
        if (reset) {
            context.diagnostic("warning: the reset stops the device and the process that it controls.");
        }
    }

    private Change idle(Device device) {
        return new Change(device.toString(), "io-idle", outputs, null, zeros().hex());
    }

    private Change run(Device device) {
        return new Change(device.toString(), "io-run", outputs, null, octets.orElseThrow().hex());
    }

    private CipData zeros() {
        return CipData.of(new byte[options.orElseThrow().outputSize()]);
    }

    private static Change reset(Device device) {
        return new Change(device.toString(), "reset", "identity/1", null, 0);
    }

    /**
     * Runs the actions, the reset last.
     *
     * @param clean whether every value is back and the audit trail works: if not, the device keeps its state
     * @return {@code false} when the audit trail does not have a line
     */
    boolean run(ProbeRun run, Stop stop, SafetyGate gate, EthipClient client, Device device, Context context,
            boolean clean) {
        String left = stop.requested() ? "the run was stopped" : "a value or the audit trail needs a person first";
        boolean go = clean && !stop.requested();
        if (outputs != null) {
            if (go) {
                own(run, stop, gate, client, device, context);
            } else {
                run.notRun("outputs " + outputs, left);
            }
        }
        if (reset) {
            if (go && audited && !stop.requested()) {
                run.check("reset", "the device restarts and answers again",
                        facts -> restart(run, stop, gate, client, device, context, facts));
            } else {
                run.notRun("reset", stop.requested() ? "the run was stopped" : left);
            }
        }
        return audited;
    }

    /**
     * Sends one change; without an audit line, the run ends its action in the normal way and starts no other.
     *
     * @return {@code false} when the request did not go out, or failed, and the audit trail does not have it
     */
    private boolean send(SafetyGate gate, Context context, Change change, Runnable request) {
        AtomicBoolean done = new AtomicBoolean();
        try {
            gate.send(change, c -> {
                request.run();
                done.set(true);
            });
        } catch (CliException e) {
            context.diagnostic("warning: " + e.getMessage());
            audited = false;
        }
        return done.get();
    }

    // ---- outputs

    private void own(ProbeRun run, Stop stop, SafetyGate gate, EthipClient client, Device device, Context context) {
        AtomicReference<IoConnection> open = new AtomicReference<>();
        AtomicReference<String> ended = new AtomicReference<>();
        IoListener listener = new IoListener() {
            @Override
            public void inputChanged(CipData received, boolean running) {
                // The checks read the last input.
            }

            @Override
            public void ended(String reason) {
                ended.set(reason);
            }
        };
        try {
            run.check("outputs " + outputs + " idle", "the device accepts zeros in idle and sends its input", facts -> {
                send(gate, context, idle(device), () -> open.set(BaseCommand.await(
                        client.openIo(device.target(), options.orElseThrow(), listener))));
                IoConnection c = open.get();
                if (c == null) {
                    return ProbeRun.fail(NO_AUDIT);
                }
                stop.pause(IO_TIME);
                facts.put("inputIntervalMs", c.inputInterval().toMillis());
                facts.put("outputIntervalMs", c.outputInterval().toMillis());
                return input(c, ended.get(), facts);
            });
            if (octets.isPresent() && open.get() != null && ended.get() == null && audited && !stop.requested()) {
                run.check("outputs " + outputs + " run", "the device accepts the data in run and sends its input",
                        facts -> {
                            facts.put("sent", ProbeRun.text(octets.orElseThrow().hex()));
                            send(gate, context, run(device), () -> {
                                open.get().output(octets.orElseThrow());
                                open.get().run(true);
                            });
                            stop.pause(IO_TIME);
                            return input(open.get(), ended.get(), facts);
                        });
            } else if (octets.isPresent()) {
                run.notRun("outputs " + outputs + " run", "the check in idle did not finish");
            }
        } finally {
            if (open.get() != null) {
                run.check("outputs " + outputs + " close", "idle again, then an answer to Forward_Close", facts -> {
                    if (ended.get() != null) {
                        return ProbeRun.absent("the connection had already ended");
                    }
                    IoConnection c = open.get();
                    c.run(false);
                    c.output(zeros());
                    // Some datagrams in idle go out before the end. A stop does not shorten this.
                    stop.complete(RPI.multipliedBy(3));
                    BaseCommand.await(c.closeAsync());
                    return ProbeRun.pass("");
                });
            }
        }
    }

    private static ProbeRun.Result input(IoConnection c, String ended, Map<String, Object> facts) {
        facts.put("input", c.input().map(d -> ProbeRun.text(d.hex())).orElse(null));
        if (ended != null) {
            return ProbeRun.fail("the connection ended: " + ended);
        }
        return c.input().map(d -> ProbeRun.pass(d.length() + " octets"))
                .orElseGet(() -> ProbeRun.fail("the device sent no input data"));
    }

    // ---- reset

    private ProbeRun.Result restart(ProbeRun run, Stop stop, SafetyGate gate, EthipClient client, Device device,
            Context context, Map<String, Object> facts) {
        try {
            if (!send(gate, context, reset(device), () -> BaseCommand.await(client.send(device.target(),
                    new ServiceRequest(ServiceCode.RESET, CipPath.of(new ClassId(1), new InstanceId(1)),
                            CipData.empty()))).requireSuccess())) {
                return ProbeRun.fail(NO_AUDIT);
            }
            facts.put("answer", "ok");
        } catch (EthipException e) {
            if (!ProbeRun.isLost(e)) {
                throw e;
            }
            // A device can restart before it answers.
            facts.put("answer", ProbeRun.reason(e));
        }
        boolean away = false;
        for (int i = 1; i <= LOOKS && !stop.pause(POLL); i++) {
            try {
                DeviceIdentity now = Identities.read(client, device);
                if (away || i >= STAYS) {
                    facts.put("looks", i);
                    facts.put("wentAway", away);
                    DeviceIdentity before = run.identity();
                    if (before != null && before.serialNumber() != now.serialNumber()) {
                        return ProbeRun.fail("another serial number answers after the reset");
                    }
                    return ProbeRun.pass(away ? "the device is back" : "the device answered all the time");
                }
            } catch (EthipException e) {
                away = true;
                context.trace("after the reset: " + ProbeRun.reason(e));
            }
        }
        facts.put("wentAway", away);
        return new ProbeRun.Result(ProbeRun.NO_ANSWER, stop.requested() ? "the run was stopped before the device was back"
                : "the device is not back");
    }
}
