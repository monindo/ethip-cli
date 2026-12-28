package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.SiteProfile;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip site}: the site profiles. */
@Command(name = "site", description = "Add, list, show, choose and remove site profiles.",
        synopsisSubcommandLabel = "COMMAND")
public final class SiteCommand implements java.util.concurrent.Callable<Integer> {

    @picocli.CommandLine.Spec
    private picocli.CommandLine.Model.CommandSpec spec;

    @picocli.CommandLine.Mixin
    private HelpOption help;

    /** Makes the command. */
    public SiteCommand() {
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getErr());
        return ExitCode.USAGE.code();
    }

    /** {@code ethip site add}. The settings come from the options of the run. */
    @Command(name = "add", description = "Add or replace a site profile, from --broadcast, --originator, --timeout, "
            + "--read-only and --device.")
    public static final class Add extends BaseCommand {

        @Parameters(index = "0", paramLabel = "NAME", description = "The name of the site.")
        private String name;

        @Option(names = "--device", paramLabel = "ALIAS=DEVICE", description = "A device alias; repeat the option.")
        private Map<String, String> devices = new LinkedHashMap<>();

        /** Makes the command. */
        public Add(Context context) {
            super(context, "site add");
        }

        @Override
        public Integer call() {
            format();
            devices.values().forEach(d -> Device.parse(d, OptionalInt.empty()));
            SiteProfile p = new SiteProfile(name, Optional.ofNullable(context.options().broadcast()),
                    Optional.ofNullable(context.options().originator()),
                    Optional.ofNullable(context.options().timeout()), context.options().readOnly(), devices,
                    List.of());
            context.session().profiles().save(p);
            String file = context.session().profiles().file(name).toString();
            emitTable(map("name", name, "file", file), new Table("NAME", "FILE").row(name, file));
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip site list}. */
    @Command(name = "list", description = "List the site profiles.")
    public static final class ListSites extends BaseCommand {

        /** Makes the command. */
        public ListSites(Context context) {
            super(context, "site list");
        }

        @Override
        public Integer call() {
            format();
            var profiles = context.session().profiles();
            String chosen = profiles.defaultName().orElse(null);
            Table table = new Table("NAME", "DEFAULT");
            List<Object> sites = new ArrayList<>();
            for (String n : profiles.names()) {
                table.row(n, n.equals(chosen) ? "yes" : null);
                sites.add(map("name", n, "default", n.equals(chosen)));
            }
            emitTable(map("sites", sites), table);
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip site show}. */
    @Command(name = "show", description = "Show a site profile.")
    public static final class Show extends BaseCommand {

        @Parameters(index = "0", arity = "0..1", paramLabel = "NAME", description = "Default: the site of the run.")
        private String name;

        /** Makes the command. */
        public Show(Context context) {
            super(context, "site show");
        }

        @Override
        public String schema() {
            return "ethip-cli/site-show/1";
        }

        @Override
        public Integer call() {
            format();
            SiteProfile p = name != null ? context.session().profiles().load(name) : context.session().profile()
                    .orElseThrow(() -> new CliException(ExitCode.USAGE, "give a site name, --site, or run 'site use'"));
            Table table = new Table("SETTING", "VALUE").row("name", p.name())
                    .row("broadcast", p.broadcast().orElse(null)).row("originator", p.originator().orElse(null))
                    .row("timeout", p.timeout().orElse(null)).row("read-only", p.readOnly());
            p.devices().keySet().stream().sorted().forEach(k -> table.row("device " + k, p.devices().get(k)));
            p.writable().forEach(w -> table.row("mcp writable", w));
            emitTable(map("name", p.name(), "broadcast", p.broadcast().orElse(null), "originator",
                    p.originator().orElse(null), "timeout", p.timeout().orElse(null), "readOnly", p.readOnly(),
                    "devices", new java.util.TreeMap<>(p.devices()), "writable", p.writable()), table);
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip site use}. */
    @Command(name = "use", description = "Choose the default site.")
    public static final class Use extends BaseCommand {

        @Parameters(index = "0", paramLabel = "NAME", description = "The name of the site.")
        private String name;

        /** Makes the command. */
        public Use(Context context) {
            super(context, "site use");
        }

        @Override
        public Integer call() {
            format();
            context.session().profiles().use(name);
            emitTable(map("default", name), new Table("DEFAULT").row(name));
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip site remove}. */
    @Command(name = "remove", description = "Remove a site profile.")
    public static final class Remove extends BaseCommand {

        @Parameters(index = "0", paramLabel = "NAME", description = "The name of the site.")
        private String name;

        /** Makes the command. */
        public Remove(Context context) {
            super(context, "site remove");
        }

        @Override
        public Integer call() {
            format();
            if (!context.session().profiles().delete(name)) {
                throw new CliException(ExitCode.USAGE, "there is no site profile '" + name + "'");
            }
            emitTable(map("removed", name), new Table("REMOVED").row(name));
            return ExitCode.SUCCESS.code();
        }
    }
}
