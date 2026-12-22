package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Table;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import picocli.CommandLine.Command;

/** {@code ethip doctor}: checks of the local settings and of discovery. */
@Command(name = "doctor", description = "Check the settings of this computer: the directories, the site profile, the "
        + "originator, the broadcast address and discovery.")
public final class DoctorCommand extends BaseCommand {

    private final Table table = new Table("CHECK", "RESULT", "DETAIL");
    private final List<Object> checks = new ArrayList<>();
    private int failed;
    private int passed;

    /** Makes the command. */
    public DoctorCommand(Context context) {
        super(context, "doctor");
    }

    @Override
    public Integer call() {
        format();
        check("state directory", () -> {
            var dir = context.session().dirs().state();
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                throw new CliException(ExitCode.INTERNAL, "cannot make " + dir + ": " + e.getMessage());
            }
            return dir.toString();
        });
        check("site profile", () -> context.session().profile().map(p -> p.name())
                .orElse("none; give --site, or run 'ethip site add'"));
        check("originator", () -> context.session().originator().map(o -> o.vendorId() + ":" + o.serial())
                .orElse("none; PCCC, class 3 and I/O need --originator"));
        check("broadcast", () -> DiscoverCommand.broadcast(context).toString());
        check("discovery", () -> {
            int n = await(context.session().client().discover(DiscoverCommand.broadcast(context),
                    Duration.ofSeconds(1))).size();
            if (n == 0) {
                throw new CliException(ExitCode.NO_ANSWER, "no device answered: check the broadcast address, the "
                        + "network interface and the firewall (TCP and UDP 44818)");
            }
            return n + " device(s) answered";
        });
        emitTable(map("checks", checks), table);
        return failed == 0 ? ExitCode.SUCCESS.code() : ExitCode.PARTIAL.code();
    }

    private void check(String name, Supplier<String> run) {
        String result = "ok";
        String detail;
        try {
            detail = run.get();
            passed++;
        } catch (CliException | EthipException e) {
            result = "fail";
            detail = e.getMessage();
            failed++;
        }
        table.row(name, result, detail);
        checks.add(map("check", name, "ok", "ok".equals(result), "detail", detail));
    }
}
