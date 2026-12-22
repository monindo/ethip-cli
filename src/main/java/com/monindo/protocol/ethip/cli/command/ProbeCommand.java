package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipException;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.json.JsonException;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip probe}: read-only checks of one device, as a report for an issue. */
@Command(name = "probe", description = "Run read-only checks on one device and make a report to attach to an issue. "
        + "It sends no change and opens no connection. The report holds no tag name, value, address or serial number.")
public final class ProbeCommand extends DeviceCommand {

    /** The logger of the anomaly reports of the libraries. */
    private static final String ANOMALIES = "com.monindo.protocol.ethip.anomaly";

    /** Kept here: the logging system holds loggers weakly, and a lost logger loses its handler. */
    private static final Logger ANOMALY_LOGGER = Logger.getLogger(ANOMALIES);

    @Option(names = "--file", paramLabel = "FILE", description = "Also write the report to this file.")
    private Path file;

    /** Makes the command. */
    public ProbeCommand(Context context) {
        super(context, "probe");
    }

    @Override
    public Integer call() {
        format();
        List<Object> anomalies = new CopyOnWriteArrayList<>();
        Handler handler = new Collector(anomalies);
        ANOMALY_LOGGER.addHandler(handler);
        context.options().collectAnomalyReports();
        try {
            return probe(anomalies);
        } finally {
            ANOMALY_LOGGER.removeHandler(handler);
        }
    }

    private int probe(List<Object> anomalies) {
        Device device = device();
        List<Object> checks = new ArrayList<>();
        Table table = new Table("CHECK", "RESULT", "DETAIL");
        DeviceIdentity identity = null;
        try {
            identity = Identities.read(client(), device);
            add(checks, table, "identity", "ok", "");
        } catch (CipException e) {
            // The device answers: the other checks still say something. No answer at all stops the command.
            add(checks, table, "identity", "refused", "CIP status " + e.status().general());
        }
        // An object or a service that a device does not have is an observation, not a fault.
        for (int attribute = 1; attribute <= 7; attribute++) {
            attribute(checks, table, device, "identity", 0x01, attribute);
        }
        for (int attribute : new int[] {1, 2, 3, 5, 6}) {
            attribute(checks, table, device, "tcpip", 0xF5, attribute);
        }
        for (int attribute : new int[] {1, 2, 3}) {
            attribute(checks, table, device, "ethernet-link", 0xF6, attribute);
        }
        check(checks, table, "get-attribute-list", () -> client().getAttributeList(device.target(), new ClassId(1),
                new InstanceId(1), List.of(new com.monindo.protocol.ethip.client.AttributeSpec(new AttributeId(1), 2))),
                r -> "");
        check(checks, table, "tag-list", () -> logix(device).listTags(),
                tags -> tags.size() + " controller tags");
        check(checks, table, "program-list", () -> logix(device).listPrograms(),
                programs -> programs.size() + " programs");
        Map<String, Object> report = map("schema", "ethip-probe/1", "time",
                context.host().clock().instant().toString(), "tool", version(), "java",
                System.getProperty("java.version"), "os", System.getProperty("os.name"), "identity",
                identity == null ? null : map("vendorId", identity.vendorId(), "deviceType", identity.deviceType(),
                        "productCode", identity.productCode(), "revision",
                        identity.revisionMajor() + "." + identity.revisionMinor(), "productName",
                        identity.productName()),
                "checks", checks, "anomalies", new ArrayList<>(anomalies));
        if (file != null) {
            try {
                SecureFiles.write(context.host().directory().resolve(file), Json.write(report, false) + "\n");
            } catch (IOException e) {
                throw new CliException(ExitCode.INTERNAL, "cannot write " + file + ": " + SecureFiles.reason(e));
            }
            context.note("note: read " + file + " before you attach it to an issue.");
        }
        emit(map("report", report), table::render);
        return identity == null ? ExitCode.PARTIAL.code() : ExitCode.SUCCESS.code();
    }

    private String version() {
        String v = VersionCommand.class.getPackage().getImplementationVersion();
        return v == null ? "development" : v;
    }

    private void attribute(List<Object> checks, Table table, Device device, String object, int cls, int attribute) {
        check(checks, table, object + "/" + attribute, () -> client().getAttribute(device.target(), new ClassId(cls),
                new InstanceId(1), new AttributeId(attribute)), d -> d.length() + " octets");
    }

    private static <T> void check(List<Object> checks, Table table, String name, Supplier<CompletionStage<T>> send,
            java.util.function.Function<T, String> detail) {
        try {
            add(checks, table, name, "ok", detail.apply(await(send.get())));
        } catch (CipException e) {
            add(checks, table, name, "refused", "CIP status " + e.status().general());
        } catch (EthipException e) {
            add(checks, table, name, "error", kind(e));
        }
    }

    /** The class of a failure: its message can hold an address. */
    private static String kind(EthipException e) {
        return e.getClass().getSimpleName();
    }

    private static void add(List<Object> checks, Table table, String name, String result, String detail) {
        checks.add(map("name", name, "result", result, "detail", detail));
        table.row(name, result, detail);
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
            if (at >= 0 && reports.size() < 8) {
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
