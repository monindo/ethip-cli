package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipException;
import com.monindo.protocol.ethip.ConnectionClosedException;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.EthipTimeoutException;
import com.monindo.protocol.ethip.cli.BuildInfo;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.json.JsonException;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.client.EthipClient;
import com.monindo.protocol.ethip.client.pccc.PcccException;
import com.monindo.protocol.ethip.diagnostics.DiagnosticEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * One run of {@code probe} or {@code probe-write}: its checks with their verdicts, what did not run, and the report.
 * The report holds the address, the names and the values of the device. Nothing sends it.
 */
final class ProbeRun implements AutoCloseable {

    /** Where the user can send a report. */
    static final String MAIL = "dev@monindo.com";

    /** The standard permits the answer. */
    static final String PASS = "pass";
    /** The device needs a known variant, and the client works with it. */
    static final String VARIANT = "variant";
    /** A difference to investigate, in the device or in the command. */
    static final String FAIL = "fail";
    /** The device does not have the function. */
    static final String NOT_APPLICABLE = "not-applicable";
    /** No answer after the retries. */
    static final String NO_ANSWER = "no-answer";

    /** Longest text of a detail or of a value in the report. */
    private static final int MAX_TEXT = 500;
    /** Most anomaly reports in one report. */
    private static final int MAX_ANOMALIES = 8;
    /** CIP general statuses that say: no such service, class, instance, attribute or path. */
    private static final Set<Integer> ABSENT = Set.of(0x04, 0x05, 0x08, 0x14, 0x16);

    private static final String ANOMALIES = "com.monindo.protocol.ethip.anomaly";
    /** Kept here: the logging system holds loggers weakly, and a lost logger loses its handler. */
    private static final Logger ANOMALY_LOGGER = Logger.getLogger(ANOMALIES);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** A verdict and its explanation. */
    record Result(String outcome, String detail) {
    }

    /** What a check does. It puts what it measured in {@code facts}. */
    @FunctionalInterface
    interface Body {
        /** Runs the check; a failure of the library becomes a verdict. */
        Result run(Map<String, Object> facts);
    }

    private record Check(String name, Result result, String expected, long requests, Map<String, Object> facts) {
    }

    private final Context context;
    private final String command;
    private final Device device;
    private final String id = String.format("%08x", RANDOM.nextInt());
    private final Instant time;
    private final List<Check> checks = new ArrayList<>();
    private final List<Map<String, Object>> notRun = new ArrayList<>();
    private final List<Object> anomalies = new CopyOnWriteArrayList<>();
    private final Handler handler = new Collector(anomalies);
    private final Map<String, Object> settings = new LinkedHashMap<>();
    private final boolean parent;
    private DeviceIdentity identity;

    ProbeRun(Context context, String command, Device device) {
        this.context = context;
        this.command = command;
        this.device = device;
        this.time = context.host().clock().instant().truncatedTo(ChronoUnit.SECONDS);
        ANOMALY_LOGGER.addHandler(handler);
        // The report has them. Without --anomaly-reports, they do not go to standard error too.
        parent = ANOMALY_LOGGER.getUseParentHandlers();
        ANOMALY_LOGGER.setUseParentHandlers(parent && context.options().anomalyReports());
        context.options().collectAnomalyReports();
        settings.put("timeoutMs", context.session().timeout().toMillis());
        settings.put("originator", context.session().originator().map(o -> o.vendorId() + ":" + o.serial())
                .orElse(null));
    }

    static Result pass(String detail) {
        return new Result(PASS, detail);
    }

    static Result variant(String detail) {
        return new Result(VARIANT, detail);
    }

    static Result fail(String detail) {
        return new Result(FAIL, detail);
    }

    static Result absent(String detail) {
        return new Result(NOT_APPLICABLE, detail);
    }

    /** Device text for the report: on one line, printable, and cut. */
    static String text(String s) {
        return text(s, MAX_TEXT);
    }

    /** Device text for the report: on one line, printable, and cut at a length. */
    static String text(String s, int max) {
        StringBuilder sb = new StringBuilder();
        String escaped = Text.escape(s);
        for (int i = 0; i < escaped.length() && sb.length() < max; i++) {
            char c = escaped.charAt(i);
            if (Character.isSurrogate(c) || Character.getType(c) == Character.FORMAT) {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.length() <= max ? sb.toString() : sb.substring(0, max);
    }

    /** Whether a failure says that the device does not have what the request names. */
    static boolean isAbsent(EthipException e) {
        return e instanceof CipException c && ABSENT.contains(c.status().general());
    }

    /** Whether a request got no answer. */
    static boolean isLost(EthipException e) {
        return e instanceof EthipTimeoutException || e instanceof ConnectionClosedException;
    }

    /** A failure in words, without a verdict. */
    static String reason(EthipException e) {
        return switch (e) {
            case CipException c -> "CIP status 0x" + Integer.toHexString(c.status().general())
                    + (c.status().extended().isEmpty() ? "" : ", extended 0x"
                            + Integer.toHexString(c.status().extended().get(0)));
            case EthipTimeoutException t -> "no answer";
            default -> text(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        };
    }

    /** A failure that is no answer of the device, in words. */
    static String unexpected(RuntimeException e) {
        Throwable cause = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
        return "unexpected: " + text(cause.getMessage() == null ? cause.getClass().getSimpleName()
                : cause.getMessage());
    }

    /** The verdict of a failure that a check did not expect. */
    static Result verdict(EthipException e) {
        if (isAbsent(e) || e instanceof PcccException) {
            return absent(reason(e));
        }
        if (isLost(e)) {
            return new Result(NO_ANSWER, reason(e));
        }
        return fail(reason(e));
    }

    /** The device settings of the run, in the report. */
    void setting(String name, Object value) {
        settings.put(name, value);
    }

    void identity(DeviceIdentity value) {
        identity = value;
    }

    DeviceIdentity identity() {
        return identity;
    }

    /** Runs one check and keeps its verdict. */
    Result check(String name, String expected, Body body) {
        EthipClient client = context.session().client();
        long before = client.statistics().count(DiagnosticEvent.Type.REQUEST);
        Map<String, Object> facts = new LinkedHashMap<>();
        Result r;
        try {
            r = body.run(facts);
        } catch (EthipException e) {
            r = verdict(e);
        } catch (IllegalArgumentException | IllegalStateException | CompletionException e) {
            // The device gave something that the library cannot use, for example a name: the other checks still run.
            r = fail(unexpected(e));
        }
        long sent = client.statistics().count(DiagnosticEvent.Type.REQUEST) - before;
        checks.add(new Check(text(name), new Result(r.outcome(), text(r.detail())), expected, sent, facts));
        context.trace("check " + name + ": " + r.outcome());
        context.progress(text(name), r.outcome(), checks.size(), 0);
        return r;
    }

    /** Notes a check that did not run, and why. */
    void notRun(String name, String reason) {
        notRun.add(BaseCommand.map("name", text(name), "reason", text(reason)));
    }

    /** Whether a check has this outcome. */
    boolean has(String outcome) {
        return checks.stream().anyMatch(c -> c.result().outcome().equals(outcome));
    }

    /** The report, with the fields that only one command has. */
    Map<String, Object> document(String schema, Map<String, Object> more) {
        BuildInfo build = BuildInfo.load();
        DeviceIdentity i = identity;
        Map<String, Object> report = BaseCommand.map("schema", schema, "id", id, "time", time.toString(),
                "tool", BaseCommand.map("ethip-cli", build.cli(), "ethip-common", build.common(), "ethip-client",
                        build.client()),
                "java", text(Runtime.version().toString()), "os", text(System.getProperty("os.name", "unknown")),
                "device", text(device.toString()), "settings", settings, "identity", i == null ? null
                        : BaseCommand.map("vendorId", i.vendorId(), "deviceType", i.deviceType(), "productCode",
                                i.productCode(), "revision", i.revisionMajor() + "." + i.revisionMinor(), "status",
                                i.status(), "serialNumber", i.serialNumber(), "productName", text(i.productName())),
                "checks", checks.stream().map(c -> BaseCommand.map("name", c.name(), "outcome",
                        c.result().outcome(), "expected", c.expected(), "detail", c.result().detail(), "requests",
                        c.requests(), "facts", c.facts())).toList(),
                "notRun", notRun);
        report.putAll(more);
        report.put("anomalies", new ArrayList<>(anomalies));
        return report;
    }

    /** Where the report goes: the file of the user, or a new name in the working directory. */
    Path file(Path chosen) {
        return context.host().directory().resolve(chosen != null ? chosen : Path.of(command + "-"
                + time.toString().substring(0, 10).replace("-", "") + "-" + id + ".json"));
    }

    static void write(Path file, Map<String, Object> report) {
        try {
            SecureFiles.write(file, Json.write(report, true) + "\n");
        } catch (IOException e) {
            throw new CliException(ExitCode.INTERNAL, "cannot write " + file + ": " + SecureFiles.reason(e));
        }
    }

    /** What the user can do with the report. */
    void end(Path file, String last) {
        context.note("report written: " + file);
        context.note("It holds the address, the names and the values of the device.");
        if (anomalies.stream().anyMatch(a -> a instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get("security")))) {
            context.note("It can show a security problem of the library. Do not publish it. Please send it to " + MAIL
                    + " only, as the security policy of the project says.");
        } else {
            context.note("Please help us: send it to " + MAIL + ", also when every check passes.");
        }
        context.note(last);
    }

    /** The checks as a table, then what did not run, then the number of each outcome. */
    String table() {
        Table t = new Table("CHECK", "OUTCOME", "REQUESTS", "DETAIL");
        Map<String, Integer> counts = new TreeMap<>();
        for (Check c : checks) {
            t.row(c.name(), c.result().outcome(), c.requests(), c.result().detail());
            counts.merge(c.result().outcome(), 1, Integer::sum);
        }
        for (Map<String, Object> n : notRun) {
            t.row(n.get("name"), "not run", 0, n.get("reason"));
        }
        List<String> parts = new ArrayList<>();
        counts.forEach((k, v) -> parts.add(v + " " + k));
        if (!notRun.isEmpty()) {
            parts.add(notRun.size() + " not run");
        }
        if (!anomalies.isEmpty()) {
            parts.add(anomalies.size() + " anomaly reports");
        }
        return t.render() + String.join(", ", parts) + System.lineSeparator();
    }

    @Override
    public void close() {
        ANOMALY_LOGGER.removeHandler(handler);
        ANOMALY_LOGGER.setUseParentHandlers(parent);
    }

    /** Keeps the JSON part of each anomaly line of the libraries. */
    private static final class Collector extends Handler {

        private final List<Object> reports;

        Collector(List<Object> reports) {
            this.reports = reports;
        }

        @Override
        public void publish(LogRecord record) {
            String line = String.valueOf(record.getMessage());
            int at = line.indexOf('{');
            if (at >= 0 && reports.size() < MAX_ANOMALIES) {
                try {
                    reports.add(JsonReader.readObject(line.substring(at)));
                } catch (JsonException e) {
                    // Not a report.
                }
            }
        }

        @Override
        public void flush() {
            // Nothing is buffered.
        }

        @Override
        public void close() {
            // Nothing to release.
        }
    }
}
