package com.monindo.protocol.ethip.cli;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Ctrl+C for a command that must finish its work first, for example to put a value back. At the signal, the process
 * asks the command to stop, then waits until the command closes this object, for a limited time. Before
 * {@link #hold()}, there is nothing to finish and the process ends at once. The command does the work on its own
 * thread: the client, the audit trail and the report are used by one thread only.
 *
 * <p>For a job of the web page, the {@link StopSignal} of the {@link Host} takes the place of the end of the process:
 * nothing waits then, because the process goes on.
 */
public final class Stop implements AutoCloseable {

    /** Requests without an answer that a command can still wait for: one write, its restore and their reads. */
    private static final int REQUESTS = 10;

    private final CountDownLatch requested = new CountDownLatch(1);
    private final CountDownLatch finished = new CountDownLatch(1);
    private volatile boolean held;
    private final Context context;
    private final Duration limit;
    private final String note;
    private final Thread hook;
    private final Runnable asked = this::ask;

    /**
     * Starts to watch for the end of the process.
     *
     * @param context where the note goes, and the timeout of one request
     * @param limit how long the process waits for the command, at least: ten request timeouts can be longer
     * @param note what the user reads after Ctrl+C
     */
    public Stop(Context context, Duration limit, String note) {
        this.context = Objects.requireNonNull(context, "context");
        Duration requests = context.session().timeout().multipliedBy(REQUESTS);
        this.limit = requests.compareTo(limit) > 0 ? requests : limit;
        this.note = Objects.requireNonNull(note, "note");
        this.hook = new Thread(this::request, "ethip-stop");
        if (context.host().stop().isPresent()) {
            context.host().stop().get().listen(asked);
        } else {
            Runtime.getRuntime().addShutdownHook(hook);
        }
    }

    /** Asks the command to stop. The signal of a job calls it. */
    private void ask() {
        requested.countDown();
        if (held) {
            context.note(note);
        }
    }

    /** Asks the command to stop and waits for it. The shutdown hook calls it. */
    void request() {
        requested.countDown();
        // A command that calls hold() after this line sees the request, and starts no work.
        if (!held) {
            return;
        }
        context.note(note);
        try {
            if (!finished.await(limit.toMillis(), TimeUnit.MILLISECONDS)) {
                context.diagnostic("stopped before the command finished: read the report and the audit trail.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** From now on, the process waits for the command. Read {@link #requested()} after it, before the work starts. */
    public void hold() {
        held = true;
    }

    /** Whether the user asked to stop. */
    public boolean requested() {
        return requested.getCount() == 0;
    }

    /**
     * Waits, but not longer than until the user asks to stop.
     *
     * @return {@code true} when the user asked to stop
     */
    public boolean pause(Duration time) {
        try {
            return requested.await(time.toNanos(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
    }

    /** Waits for the whole time, also after the user asked to stop: for work that must not be cut. */
    public void complete(Duration time) {
        try {
            if (finished.await(time.toNanos(), TimeUnit.NANOSECONDS)) {
                throw new IllegalStateException("the command has finished");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The command has finished: the process can end. */
    @Override
    public void close() {
        finished.countDown();
        if (context.host().stop().isPresent()) {
            context.host().stop().get().forget(asked);
            return;
        }
        try {
            Runtime.getRuntime().removeShutdownHook(hook);
        } catch (IllegalStateException e) {
            // The process ends already, and the hook runs.
        }
    }
}
