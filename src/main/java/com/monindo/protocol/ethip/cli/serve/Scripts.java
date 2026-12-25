package com.monindo.protocol.ethip.cli.serve;

import com.monindo.protocol.ethip.cli.output.Text;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs the programs of {@code serve}: the argument list as it is, never through a shell; an environment that holds
 * only what the caller gives; standard error kept to its first line; standard output read up to a limit. A program
 * that runs too long, or writes more than the limit, is killed with its child processes.
 */
final class Scripts {

    /** The bytes of standard error kept, for the first line of a failure. */
    private static final int ERROR_BYTES = 4096;
    /** How long the readers may still take once the program has ended, when a child keeps a pipe open. */
    private static final long DRAIN_MILLIS = 1000;
    /** The characters of the first line of standard error in a message. */
    private static final int ERROR_LINE = 200;

    private Scripts() {
    }

    /**
     * What a run gave.
     *
     * @param exit the exit status, or -1 when the program did not end by itself
     * @param output standard output, at most the limit
     * @param timedOut the program ran longer than the timeout and was killed
     * @param overLimit the program wrote more than the limit and was killed
     * @param failure why the program could not start, or an empty text
     * @param error the first line of standard error, escaped, or an empty text
     */
    record Result(int exit, byte[] output, boolean timedOut, boolean overLimit, String failure, String error) {

        Result {
            output = output.clone();
        }

        /** Standard output as text. */
        String text() {
            return new String(output, StandardCharsets.UTF_8);
        }

        /** Whether the program ended by itself with status 0 and within its limits. */
        boolean ok() {
            return failure.isEmpty() && !timedOut && !overLimit && exit == 0;
        }

        /** Why the run failed, for a message: never text of standard output. */
        String why(Duration timeout, int limit) {
            if (!failure.isEmpty()) {
                return "the program cannot start: " + failure;
            }
            if (timedOut) {
                return "the program did not finish in " + com.monindo.protocol.ethip.cli.config.Durations.format(
                        timeout) + "; it was stopped";
            }
            if (overLimit) {
                return "the program wrote more than " + limit + " bytes; it was stopped";
            }
            return "the program ended with status " + exit + (error.isEmpty() ? "" : ": " + error);
        }
    }

    /**
     * Runs a program and waits for it.
     *
     * @param argv the program and its arguments
     * @param env the whole environment of the program
     * @param input what the program reads on standard input; empty: standard input is closed at once
     * @param timeout the longest run
     * @param limit the most bytes of standard output
     * @return what the run gave
     * @throws InterruptedException if the thread is interrupted; the program is then killed
     */
    static Result run(List<String> argv, Map<String, String> env, byte[] input, Duration timeout, int limit)
            throws InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(argv);
        pb.environment().clear();
        pb.environment().putAll(env);
        Process p;
        try {
            p = pb.start();
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            return new Result(-1, new byte[0], false, false, Text.oneLine(String.valueOf(e.getMessage())), "");
        }
        AtomicBoolean over = new AtomicBoolean();
        Reader out = new Reader(p.getInputStream(), limit, () -> {
            over.set(true);
            kill(p);
        });
        Reader err = new Reader(p.getErrorStream(), ERROR_BYTES, null);
        Thread outThread = Thread.ofVirtual().name("ethip-serve-out").start(out);
        Thread errThread = Thread.ofVirtual().name("ethip-serve-err").start(err);
        // On its own thread: a program that does not read blocks the write, and the timeout must still count.
        Thread.ofVirtual().name("ethip-serve-in").start(() -> write(p, input));
        try {
            boolean ended;
            try {
                ended = p.waitFor(timeout.toNanos(), TimeUnit.NANOSECONDS);
            } catch (InterruptedException e) {
                kill(p);
                throw e;
            }
            if (!ended) {
                kill(p);
            }
            outThread.join(DRAIN_MILLIS);
            errThread.join(DRAIN_MILLIS);
            close(p);
            int exit = ended && !over.get() ? p.exitValue() : -1;
            return new Result(exit, out.bytes(), !ended && !over.get(), over.get(), "", firstLine(err.bytes()));
        } finally {
            if (p.isAlive()) {
                kill(p);
            }
        }
    }

    private static void write(Process p, byte[] input) {
        try (OutputStream in = p.getOutputStream()) {
            in.write(input);
        } catch (IOException e) {
            // The program does not read its input, or has already ended.
        }
    }

    /**
     * Kills the program and every process that it started, the children first noted, then the program. It uses the
     * handle: on Linux {@link Process#destroyForcibly()} also closes standard input, and that waits for a blocked
     * write, which ends only when the children are dead too.
     */
    static void kill(Process p) {
        List<ProcessHandle> children = p.descendants().toList();
        p.toHandle().destroyForcibly();
        children.forEach(ProcessHandle::destroyForcibly);
    }

    private static void close(Process p) {
        for (java.io.Closeable c : List.of(p.getInputStream(), p.getErrorStream())) {
            try {
                c.close();
            } catch (IOException e) {
                // nothing more to read
            }
        }
    }

    private static String firstLine(byte[] bytes) {
        String s = new String(bytes, StandardCharsets.UTF_8).strip();
        int nl = s.indexOf('\n');
        String line = (nl < 0 ? s : s.substring(0, nl)).strip();
        if (line.length() > ERROR_LINE) {
            line = line.substring(0, ERROR_LINE) + "...";
        }
        return Text.escape(line);
    }

    /**
     * Keeps a stream up to a limit; one byte more calls {@code over} and stops. Without {@code over} it reads on and
     * drops the rest, because a program whose pipe is full waits forever.
     */
    private static final class Reader implements Runnable {
        private final InputStream in;
        private final int limit;
        private final Runnable over;
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        Reader(InputStream in, int limit, Runnable over) {
            this.in = Objects.requireNonNull(in, "in");
            this.limit = limit;
            this.over = over;
        }

        @Override
        public void run() {
            byte[] chunk = new byte[8192];
            try {
                int n;
                while ((n = in.read(chunk)) >= 0) {
                    synchronized (buffer) {
                        int room = limit - buffer.size();
                        buffer.write(chunk, 0, Math.min(n, room));
                        if (n > room && over != null) {
                            over.run();
                            return;
                        }
                    }
                }
            } catch (IOException e) {
                // The stream was closed: the program was killed or has ended.
            }
        }

        byte[] bytes() {
            synchronized (buffer) {
                return buffer.toByteArray();
            }
        }
    }
}
