package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.RootCommand;
import com.monindo.protocol.ethip.cli.config.SiteProfile;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.output.Text;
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
@Command(name = "site", description = "Add, list, show, change, choose and remove site profiles.",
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

        @Option(names = "--description", paramLabel = "TEXT", description = "One line about the site, at most 200 "
                + "characters.")
        private String description;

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
                    List.of(), Optional.ofNullable(description));
            context.session().profiles().save(p);
            String file = context.session().profiles().file(name).toString();
            emitTable(map("name", name, "file", file), new Table("NAME", "FILE").row(name, file));
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip site set}. The new settings come from the options of the run. */
    @Command(name = "set", description = "Change settings of a site profile, from --broadcast, --originator, "
            + "--timeout, --read-only and the options below. The other settings and the comments of the file stay.")
    public static final class SetSite extends BaseCommand {

        private static final List<String> KEYS = List.of("broadcast", "originator", "timeout", "description",
                "read-only");

        @Parameters(index = "0", paramLabel = "NAME", description = "The name of the site.")
        private String name;

        @Option(names = "--device", paramLabel = "ALIAS=DEVICE", description = "Add or replace a device alias; repeat "
                + "the option.")
        private Map<String, String> devices = new LinkedHashMap<>();

        @Option(names = "--remove-device", paramLabel = "ALIAS", description = "Remove a device alias; repeat the "
                + "option.")
        private List<String> removed = new ArrayList<>();

        @Option(names = "--description", paramLabel = "TEXT", description = "One line about the site, at most 200 "
                + "characters.")
        private String description;

        @Option(names = "--unset", paramLabel = "SETTING", description = "Remove a setting: broadcast, originator, "
                + "timeout, description or read-only; repeat the option.")
        private List<String> unset = new ArrayList<>();

        /** Makes the command. */
        public SetSite(Context context) {
            super(context, "site set");
        }

        @Override
        public Integer call() {
            format();
            devices.values().forEach(d -> Device.parse(d, OptionalInt.empty()));
            RootCommand o = context.options();
            List<String> given = new ArrayList<>();
            add(given, "broadcast", o.broadcast() != null);
            add(given, "originator", o.originator() != null);
            add(given, "timeout", o.timeout() != null);
            add(given, "description", description != null);
            add(given, "read-only", o.readOnly());
            for (String key : unset) {
                if (!KEYS.contains(key)) {
                    throw new CliException(ExitCode.USAGE, "--unset is one of " + String.join(", ", KEYS));
                }
                if (given.contains(key)) {
                    throw new CliException(ExitCode.USAGE, "give a value for " + key + ", or --unset, not both");
                }
            }
            if (given.isEmpty() && unset.isEmpty() && devices.isEmpty() && removed.isEmpty()) {
                throw new CliException(ExitCode.USAGE, "give at least one setting to change");
            }
            var profiles = context.session().profiles();
            boolean kept = profiles.change(name, this::next);
            String file = profiles.file(name).toString();
            if (!kept) {
                context.note("note: the file was written again: its comments and the order of its keys are gone.");
            }
            emitTable(map("name", name, "file", file, "commentsKept", kept), new Table("NAME", "FILE").row(name, file));
            return ExitCode.SUCCESS.code();
        }

        private SiteProfile next(SiteProfile p) {
            RootCommand o = context.options();
            Map<String, String> all = new LinkedHashMap<>(p.devices());
            for (String alias : removed) {
                if (all.remove(alias) == null) {
                    throw new CliException(ExitCode.USAGE, "the profile has no device '" + Text.oneLine(alias) + "'");
                }
            }
            all.putAll(devices);
            return new SiteProfile(p.name(), value("broadcast", o.broadcast(), p.broadcast()),
                    value("originator", o.originator(), p.originator()), value("timeout", o.timeout(), p.timeout()),
                    o.readOnly() || p.readOnly() && !unset.contains("read-only"), all, p.writable(),
                    value("description", description, p.description()));
        }

        private Optional<String> value(String key, String given, Optional<String> now) {
            return given != null ? Optional.of(given) : unset.contains(key) ? Optional.empty() : now;
        }

        private static void add(List<String> list, String key, boolean given) {
            if (given) {
                list.add(key);
            }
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
            Table table = new Table("NAME", "DEFAULT", "READ-ONLY", "DESCRIPTION");
            List<Object> sites = new ArrayList<>();
            for (String n : profiles.names()) {
                boolean def = n.equals(chosen);
                SiteProfile p = null;
                String error = null;
                try {
                    p = profiles.load(n);
                } catch (CliException e) {
                    // One file that cannot be read does not hide the other sites.
                    error = Text.oneLine(e.getMessage());
                }
                String about = p == null ? "cannot be read" : p.description().orElse(null);
                table.row(n, def ? "yes" : null, p != null && p.readOnly() ? "yes" : null, about);
                sites.add(map("name", n, "default", def, "description", p == null ? null : about, "readOnly",
                        p == null ? null : p.readOnly(), "devices", p == null ? null : p.devices().size(), "error",
                        error));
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
                    .row("description", p.description().orElse(null))
                    .row("broadcast", p.broadcast().orElse(null)).row("originator", p.originator().orElse(null))
                    .row("timeout", p.timeout().orElse(null)).row("read-only", p.readOnly());
            p.devices().keySet().stream().sorted().forEach(k -> table.row("device " + k, p.devices().get(k)));
            p.writable().forEach(w -> table.row("mcp writable", w));
            emitTable(map("name", p.name(), "description", p.description().orElse(null),
                    "broadcast", p.broadcast().orElse(null), "originator",
                    p.originator().orElse(null), "timeout", p.timeout().orElse(null), "readOnly", p.readOnly(),
                    "devices", new java.util.TreeMap<>(p.devices()), "writable", p.writable()), table);
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip site use}. */
    @Command(name = "use", description = "Choose the default site, or have none.")
    public static final class Use extends BaseCommand {

        @Parameters(index = "0", arity = "0..1", paramLabel = "NAME", description = "The name of the site.")
        private String name;

        @Option(names = "--none", description = "Have no default site: each command then needs --site or ETHIP_SITE "
                + "to use a site.")
        private boolean none;

        /** Makes the command. */
        public Use(Context context) {
            super(context, "site use");
        }

        @Override
        public Integer call() {
            format();
            if (none == (name != null)) {
                throw new CliException(ExitCode.USAGE, "give the name of a site, or --none");
            }
            if (none) {
                context.session().profiles().useNone();
            } else {
                context.session().profiles().use(name);
            }
            emitTable(map("default", name), new Table("DEFAULT").row(none ? "none" : name));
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
