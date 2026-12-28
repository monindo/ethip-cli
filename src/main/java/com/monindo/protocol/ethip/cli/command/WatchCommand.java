package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Stop;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.output.Csv;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip watch}: poll data and write each change. */
@Command(name = "watch", description = "Poll tags, PCCC addresses or CIP paths, and write one line for each change.")
public final class WatchCommand extends DeviceCommand {

    private static final List<OutputFormat> OUTPUTS = List.of(OutputFormat.TABLE, OutputFormat.JSONL,
            OutputFormat.CSV);

    @Parameters(index = "1..*", arity = "1..*", paramLabel = "NAME", description = "The data names.")
    private List<String> names;

    @Option(names = "--poll", paramLabel = "DURATION", defaultValue = "1s", description = "The period, at least 100ms.")
    private String poll;

    @Option(names = "--duration", paramLabel = "DURATION", description = "Stop after this time. Without it and "
            + "without --count: until Ctrl+C.")
    private String duration;

    @Option(names = "--count", paramLabel = "N", description = "Stop after this number of polls.")
    private Long count;

    /** Makes the command. */
    public WatchCommand(Context context) {
        super(context, "watch");
    }

    @Override
    public List<OutputFormat> outputs() {
        return OUTPUTS;
    }

    @Override
    public Integer call() {
        OutputFormat format = context.format("watch", OUTPUTS);
        Duration period = duration(poll, "--poll");
        if (period.compareTo(Limits.MIN_PERIOD) < 0) {
            throw new CliException(ExitCode.USAGE, "--poll is at least 100ms");
        }
        if (names.size() > Limits.MAX_NAMES || count != null && count < 1) {
            throw new CliException(ExitCode.USAGE, "at most " + Limits.MAX_NAMES + " names, and --count at least 1");
        }
        List<DataRef> refs = names.stream().map(DataRef::parse).toList();
        Device device = device();
        long end = duration == null ? Long.MAX_VALUE : System.nanoTime() + duration(duration, "--duration").toNanos();
        if (format == OutputFormat.CSV) {
            context.print("time,name,value,error\r\n");
        } else if (format == OutputFormat.TABLE) {
            context.println("TIME                      NAME  VALUE");
        }
        Map<DataRef, String> last = new HashMap<>();
        int ok = 0;
        EthipException failure = null;
        try (Stop stop = new Stop(context, Duration.ZERO, "stopping")) {
            for (long n = 1;; n++) {
                for (DataRef ref : refs) {
                    if (stop.requested()) {
                        break;
                    }
                    Object value = null;
                    String text = null;
                    String error = null;
                    try {
                        Reads.Value v = Reads.read(context.session(), device, ref, 1);
                        value = v.json();
                        text = v.text();
                        ok++;
                    } catch (EthipException e) {
                        failure = e;
                        error = e.getMessage();
                    }
                    String state = text + "\u0000" + error;
                    if (!Objects.equals(state, last.put(ref, state))) {
                        write(format, ref, value, text, error);
                    }
                }
                if (count != null && n >= count || System.nanoTime() + period.toNanos() > end) {
                    break;
                }
                if (stop.pause(period)) {
                    break;
                }
            }
        }
        if (ok == 0 && failure != null) {
            throw failure;
        }
        return ExitCode.SUCCESS.code();
    }

    private void write(OutputFormat format, DataRef ref, Object value, String text, String error) {
        String time = context.host().clock().instant().toString();
        switch (format) {
            case JSONL -> context.println(Json.write(map("schema", schema(), "time", time, "name", ref.toString(),
                    "value", value, "error", error), false));
            case CSV -> context.print(Csv.line(Arrays.asList(time, ref.toString(), text, error)));
            default -> context.println(time + "  " + Text.escape(ref.toString()) + "  "
                    + Text.escape(error == null ? text : "error: " + error));
        }
    }

    private static Duration duration(String text, String option) {
        return Durations.parse(text).filter(d -> !d.isZero())
                .orElseThrow(() -> new CliException(ExitCode.USAGE, option + " is a duration, for example 500ms"));
    }
}
