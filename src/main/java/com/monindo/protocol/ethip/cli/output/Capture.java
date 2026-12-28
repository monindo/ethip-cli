package com.monindo.protocol.ethip.cli.output;

import java.io.Writer;

/** Keeps what a command writes, up to a limit; beyond it, the text is cut. */
public final class Capture extends Writer {

    private final StringBuilder sb = new StringBuilder();
    private final int max;
    private boolean overflow;

    /**
     * Makes an empty text.
     *
     * @param max the most characters
     */
    public Capture(int max) {
        this.max = max;
    }

    @Override
    public synchronized void write(char[] chars, int off, int len) {
        int room = max - sb.length();
        overflow |= len > room;
        sb.append(chars, off, Math.max(0, Math.min(len, room)));
    }

    @Override
    public void flush() {
        // Nothing is buffered.
    }

    @Override
    public void close() {
        // Nothing to release.
    }

    /** Whether text was cut. */
    public synchronized boolean overflow() {
        return overflow;
    }

    @Override
    public synchronized String toString() {
        return sb.toString();
    }
}
