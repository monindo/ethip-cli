package com.monindo.protocol.ethip.cli;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * One run of the CLI in this process, with its exit code and what it wrote.
 *
 * @param code the exit code
 * @param out standard output
 * @param err standard error
 */
public record CliRun(int code, String out, String err) {

    /** Runs the CLI as if no person reads its output (the default output is JSON). */
    public static CliRun of(String... args) {
        return run(false, args);
    }

    /** Runs the CLI as if a person reads its output on a terminal. */
    public static CliRun onTerminal(String... args) {
        return run(true, args);
    }

    private static CliRun run(boolean terminal, String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int code = Main.run(args, new PrintWriter(out, true), new PrintWriter(err, true), terminal);
        return new CliRun(code, out.toString(), err.toString());
    }
}
