package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.TagList;
import com.monindo.protocol.ethip.client.logix.StructureTags;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code ethip tags}: the tags of a Logix controller and tag list files. */
@Command(name = "tags", description = "List, export, check and compare the tags of a Logix controller.",
        synopsisSubcommandLabel = "COMMAND")
public final class TagsCommand implements java.util.concurrent.Callable<Integer> {

    @picocli.CommandLine.Spec
    private picocli.CommandLine.Model.CommandSpec spec;

    @picocli.CommandLine.Mixin
    private HelpOption help;

    /** Makes the command. */
    public TagsCommand() {
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getErr());
        return ExitCode.USAGE.code();
    }

    /** Reads the tags of a controller, controller scope first, then one program after the other. */
    static TagList live(LogixClient logix) {
        List<TagList.Entry> tags = new ArrayList<>();
        for (var t : BaseCommand.await(logix.listTags(StructureTags.ALL))) {
            tags.add(new TagList.Entry(t.name(), t.type().map(Enum::name).orElse("STRUCT"),
                    t.dimensions() == 0 ? 1 : 0));
        }
        for (String program : BaseCommand.await(logix.listPrograms())) {
            for (var t : BaseCommand.await(logix.listProgramTags(program, StructureTags.ALL))) {
                tags.add(new TagList.Entry(t.tagName().value(), t.type().map(Enum::name).orElse("STRUCT"),
                        t.dimensions() == 0 ? 1 : 0));
            }
        }
        return new TagList(tags, List.of());
    }

    static Table table(TagList list) {
        Table table = new Table("NAME", "TYPE", "COUNT");
        list.tags().forEach(e -> table.row(e.name(), e.type(), e.count() == 0 ? "array" : e.count()));
        return table;
    }

    /** {@code ethip tags list}. */
    @Command(name = "list", description = "List the tags of the controller and of its programs.")
    public static final class ListTags extends DeviceCommand {

        /** Makes the command. */
        public ListTags(Context context) {
            super(context, "tags list");
        }

        @Override
        public Integer call() {
            format();
            Device device = device();
            TagList list = live(logix(device));
            emitTable(map("device", device.toString(), "tags", list.entries()), table(list));
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip tags export}. */
    @Command(name = "export", description = "Write the tags of a controller to a CSV or JSON file.")
    public static final class Export extends DeviceCommand {

        @Option(names = "--file", paramLabel = "FILE", required = true,
                description = "The file to write; JSON when its name ends with .json, else CSV.")
        private Path file;

        /** Makes the command. */
        public Export(Context context) {
            super(context, "tags export");
        }

        @Override
        public Integer call() {
            format();
            Device device = device();
            TagList list = live(logix(device));
            Path target = context.host().directory().resolve(file);
            try {
                SecureFiles.write(target, file.toString().endsWith(".json") ? list.toJson() : list.toCsv());
            } catch (IOException e) {
                throw new CliException(ExitCode.INTERNAL, "cannot write " + file + ": " + SecureFiles.reason(e));
            }
            Table table = new Table("FILE", "TAGS").row(file, list.tags().size());
            emitTable(map("file", file.toString(), "tags", list.tags().size()), table);
            return ExitCode.SUCCESS.code();
        }
    }

    /** {@code ethip tags check}. */
    @Command(name = "check", description = "Check a tag list file.")
    public static final class Check extends BaseCommand {

        @Parameters(index = "0", paramLabel = "FILE", description = "The CSV or JSON file.")
        private Path file;

        /** Makes the command. */
        public Check(Context context) {
            super(context, "tags check");
        }

        @Override
        public Integer call() {
            format();
            TagList list = TagList.read(context.host().directory().resolve(file));
            Table table = new Table("PROBLEM");
            list.problems().forEach(table::row);
            emit(map("file", file.toString(), "tags", list.tags().size(), "problems", list.problems()),
                    () -> list.problems().isEmpty() ? list.tags().size() + " tags, no problem" + System.lineSeparator()
                            : table.render());
            return list.problems().isEmpty() ? ExitCode.SUCCESS.code() : ExitCode.PARTIAL.code();
        }
    }

    /** {@code ethip tags diff}. */
    @Command(name = "diff", description = "Compare two tag list files, or a file with the tags of a device.")
    public static final class Diff extends BaseCommand {

        @Parameters(index = "0", paramLabel = "FILE", description = "The first file.")
        private Path first;

        @Parameters(index = "1", paramLabel = "OTHER", description = "The second file, or a device with --live.")
        private String second;

        @Option(names = "--live", description = "The second argument is a device.")
        private boolean live;

        @Option(names = "--slot", paramLabel = "N", description = "With --live: the slot of the controller.")
        private Integer slot;

        /** Makes the command. */
        public Diff(Context context) {
            super(context, "tags diff");
        }

        @Override
        public Integer call() {
            format();
            Map<String, TagList.Entry> a = index(TagList.read(context.host().directory().resolve(first)));
            TagList other = live ? live(context.session().client().logix(context.session()
                    .device(second, slot == null ? OptionalInt.empty() : OptionalInt.of(slot)).target()))
                    : TagList.read(context.host().directory().resolve(second));
            Map<String, TagList.Entry> b = index(other);
            Table table = new Table("CHANGE", "NAME", "BEFORE", "AFTER");
            List<Object> changes = new ArrayList<>();
            a.forEach((name, e) -> {
                TagList.Entry f = b.get(name);
                if (f == null) {
                    add(table, changes, "removed", e.name(), describe(e), null);
                } else if (!e.type().equals(f.type()) || e.count() != 0 && f.count() != 0 && e.count() != f.count()) {
                    add(table, changes, "changed", e.name(), describe(e), describe(f));
                }
            });
            b.forEach((name, f) -> {
                if (!a.containsKey(name)) {
                    add(table, changes, "added", f.name(), null, describe(f));
                }
            });
            emitTable(map("changes", changes), table);
            return ExitCode.SUCCESS.code();
        }

        private static void add(Table table, List<Object> changes, String change, String name, String before,
                String after) {
            table.row(change, name, before, after);
            changes.add(map("change", change, "name", name, "before", before, "after", after));
        }

        private static String describe(TagList.Entry e) {
            return e.type() + (e.count() > 1 ? "[" + e.count() + "]" : "");
        }

        private static Map<String, TagList.Entry> index(TagList list) {
            Map<String, TagList.Entry> m = new LinkedHashMap<>();
            list.tags().forEach(e -> m.put(com.monindo.protocol.ethip.cli.Ascii.lower(e.name()), e));
            return m;
        }
    }
}
