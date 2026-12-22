package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import com.monindo.protocol.ethip.cli.output.Table;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;
import picocli.CommandLine.Mixin;

/** What the commands share: the run, the {@code --help} option, the output and waiting for an answer. */
abstract class BaseCommand implements Callable<Integer>, Documented {

    /** The formats of a command with a table. */
    static final List<OutputFormat> TABLE_JSON = List.of(OutputFormat.TABLE, OutputFormat.JSON);

    /** The run. */
    final Context context;

    private final String command;

    @Mixin
    private HelpOption help;

    BaseCommand(Context context, String command) {
        this.context = context;
        this.command = command;
    }

    /** Whether this is a command of {@code ethip pccc}. */
    final boolean isPccc() {
        return command.startsWith("pccc ");
    }

    @Override
    public List<OutputFormat> outputs() {
        return TABLE_JSON;
    }

    @Override
    public String schema() {
        return "ethip-cli/" + command.replace(' ', '-') + "/1";
    }

    /** The output format of this run. */
    final OutputFormat format() {
        return context.format(command, outputs());
    }

    /** Writes the result as JSON with the schema of the command, or as its table. */
    final void emit(Map<String, Object> fields, Supplier<String> text) {
        if (format() == OutputFormat.JSON) {
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("schema", schema());
            doc.putAll(fields);
            context.println(Json.write(doc, true));
        } else {
            context.print(text.get());
        }
    }

    /** Writes a result whose table is one table. */
    final void emitTable(Map<String, Object> fields, Table table) {
        emit(fields, table::render);
    }

    /** Waits for an answer of the library; a failure is thrown with its own type. */
    static <T> T await(CompletionStage<T> stage) {
        try {
            return stage.toCompletableFuture().join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof EthipException cause) {
                throw cause;
            }
            throw e;
        }
    }

    /** The exit code of success, or of a partial or failed result. */
    static int outcome(int ok, int failed) {
        return failed == 0 ? ExitCode.SUCCESS.code() : ok == 0 ? ExitCode.DEVICE_ERROR.code() : ExitCode.PARTIAL.code();
    }

    /** A map of the given keys and values, in order; values may be {@code null}. */
    static Map<String, Object> map(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((String) pairs[i], pairs[i + 1]);
        }
        return m;
    }
}
