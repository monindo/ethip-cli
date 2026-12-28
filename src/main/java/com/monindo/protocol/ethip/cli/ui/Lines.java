package com.monindo.protocol.ethip.cli.ui;

import java.io.Writer;
import java.util.function.Consumer;

/** Gives each line that a command writes as soon as it is complete. A line over the limit is cut. */
final class Lines extends Writer {

    private final StringBuilder line = new StringBuilder();
    private final Consumer<String> to;
    private final int max;
    private boolean cut;

    Lines(Consumer<String> to, int max) {
        this.to = to;
        this.max = max;
    }

    @Override
    public synchronized void write(char[] chars, int off, int len) {
        for (int i = off; i < off + len; i++) {
            if (chars[i] == '\n') {
                end();
            } else if (line.length() < max) {
                line.append(chars[i]);
            } else {
                cut = true;
            }
        }
    }

    /** Whether a line was cut. */
    synchronized boolean cut() {
        return cut;
    }

    private void end() {
        String text = line.toString().strip();
        line.setLength(0);
        if (!text.isEmpty()) {
            to.accept(text);
        }
    }

    @Override
    public void flush() {
        // A line goes out at its end only.
    }

    @Override
    public synchronized void close() {
        end();
    }
}
