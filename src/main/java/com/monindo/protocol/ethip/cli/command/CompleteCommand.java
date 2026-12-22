package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.OutputFormat;
import java.util.ArrayList;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

/** {@code ethip __complete}: the words that the completion scripts offer. It reads only the site profiles. */
@Command(name = "__complete", hidden = true, description = "Print the words that completion offers.")
public final class CompleteCommand extends BaseCommand {

    @Parameters(index = "0", paramLabel = "KIND", description = "sites or devices.")
    private String kind;

    /** Makes the command. */
    public CompleteCommand(Context context) {
        super(context, "__complete");
    }

    @Override
    public List<OutputFormat> outputs() {
        return List.of(OutputFormat.TABLE);
    }

    @Override
    public String schema() {
        return null;
    }

    @Override
    public Integer call() {
        List<String> words = new ArrayList<>();
        try {
            switch (kind) {
                case "sites" -> words.addAll(context.session().profiles().names());
                case "devices" -> context.session().profile()
                        .ifPresent(p -> words.addAll(p.devices().keySet().stream().sorted().toList()));
                default -> {
                    // nothing to offer
                }
            }
        } catch (CliException e) {
            return ExitCode.SUCCESS.code();
        }
        for (String w : words) {
            if (Completion.TOKEN.matcher(w).matches()) {
                context.println(w);
            }
        }
        return ExitCode.SUCCESS.code();
    }
}
