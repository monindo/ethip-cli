package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.safety.AuditLog;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip audit}: the record of changes, and the health of a device. */
@Command(name = "audit", description = "Show the record of changes, or check the health of a device.",
        synopsisSubcommandLabel = "COMMAND")
public final class AuditCommand implements Callable<Integer> {

    @picocli.CommandLine.Spec
    private picocli.CommandLine.Model.CommandSpec spec;

    @picocli.CommandLine.Mixin
    private HelpOption help;

    /** Makes the command. */
    public AuditCommand() {
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getErr());
        return ExitCode.USAGE.code();
    }

    /** {@code ethip audit log}. */
    @Command(name = "log", description = "Show the changes that ethip sent or accepted on this computer.")
    public static final class Log extends BaseCommand {

        @Option(names = "--session", paramLabel = "ID", description = "The changes of one session.")
        private String session;

        @Option(names = {"--last", "--limit"}, paramLabel = "N", defaultValue = "20", description = "The last N "
                + "lines. Default: ${DEFAULT-VALUE}. --limit is the earlier name.")
        private int limit;

        /** Makes the command. */
        public Log(Context context) {
            super(context, "audit log");
        }

        @Override
        public Integer call() {
            format();
            if (limit < 1) {
                throw new CliException(ExitCode.USAGE, "--last is 1 or more");
            }
            List<Map<String, Object>> all = AuditLog.read(context.session().audit().file()).stream()
                    .filter(l -> session == null || String.valueOf(l.get("session")).startsWith(session)).toList();
            List<Map<String, Object>> lines = all.subList(Math.max(0, all.size() - limit), all.size());
            Table table = new Table("TIME", "SESSION", "VIA", "DEVICE", "SERVICE", "TARGET", "BEFORE", "SENT",
                    "RESULT");
            lines.forEach(l -> table.row(l.get("time"), l.get("session"), l.get("via"), l.get("device"), l.get("service"),
                    l.get("target"), l.get("before"), l.get("sent"), l.get("result")));
            emitTable(map("file", context.session().audit().file().toString(), "lines", lines), table);
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip audit health}. */
    @Command(name = "health", description = "Check the status word, the link and the network settings of a device. "
            + "It only reads.")
    public static final class Health extends DeviceCommand {

        /** Makes the command. */
        public Health(Context context) {
            super(context, "audit health");
        }

        @Override
        public Integer call() {
            format();
            Device device = device();
            List<Object> findings = new ArrayList<>();
            Table table = new Table("SEVERITY", "CHECK", "FINDING");
            int[] problems = {0};
            Finder find = (severity, check, message) -> {
                if (severity.equals("problem")) {
                    problems[0]++;
                }
                table.row(severity, check, message);
                findings.add(map("severity", severity, "check", check, "message", message));
            };
            status(find, Identities.read(client(), device).status());
            try {
                link(find, Networks.read(client(), device,
                        (name, why) -> find.add("info", "network", name + " cannot be read")));
            } catch (EthipException e) {
                find.add("info", "network", "the network objects cannot be read: " + e.getMessage());
            }
            emit(map("device", device.toString(), "problems", problems[0], "findings", findings),
                    () -> findings.isEmpty() ? "no finding" + System.lineSeparator() : table.render());
            return problems[0] == 0 ? ExitCode.SUCCESS.code() : ExitCode.PARTIAL.code();
        }
    }

    /** Takes one finding. */
    @FunctionalInterface
    interface Finder {
        void add(String severity, String check, String message);
    }

    /** The fault bits of the status word of the Identity object. */
    static void status(Finder find, int status) {
        if ((status & 0x100) != 0) {
            find.add("warning", "status", "minor recoverable fault");
        }
        if ((status & 0x200) != 0) {
            find.add("problem", "status", "minor unrecoverable fault");
        }
        if ((status & 0x400) != 0) {
            find.add("problem", "status", "major recoverable fault");
        }
        if ((status & 0x800) != 0) {
            find.add("problem", "status", "major unrecoverable fault");
        }
    }

    /** The flags of the Ethernet Link object. */
    static void link(Finder find, Map<String, Object> network) {
        if (network.get("linkFlags") instanceof Long flags) {
            if ((flags & 1) == 0) {
                find.add("problem", "link", "the link is down");
            } else if ((flags & 2) == 0) {
                find.add("warning", "link", "the link is half duplex");
            }
        }
        if (network.get("speedMbps") instanceof Long speed && speed > 0 && speed < 100) {
            find.add("warning", "link", "the link speed is " + speed + " Mbit/s");
        }
    }
}
