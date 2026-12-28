package com.monindo.protocol.ethip.cli;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Asks one run to stop, in a process that goes on: a job of the web page. {@link Stop} listens to it in place of the
 * end of the process, so that the command does the same work at its end as after Ctrl+C. Thread-safe.
 */
public final class StopSignal {

    private final List<Runnable> listeners = new ArrayList<>();
    private boolean requested;

    /** Makes a signal that nobody requested. */
    public StopSignal() {
        // nothing to set
    }

    /** Asks the run to stop. The second call does nothing. */
    public void request() {
        List<Runnable> all;
        synchronized (this) {
            if (requested) {
                return;
            }
            requested = true;
            all = List.copyOf(listeners);
        }
        all.forEach(Runnable::run);
    }

    /** Whether the run was asked to stop. */
    public synchronized boolean requested() {
        return requested;
    }

    /** Runs an action at the request, or now when the request came before. The action must return soon. */
    public void listen(Runnable action) {
        Objects.requireNonNull(action, "action");
        synchronized (this) {
            if (!requested) {
                listeners.add(action);
                return;
            }
        }
        action.run();
    }

    /** Forgets an action. */
    public synchronized void forget(Runnable action) {
        listeners.remove(action);
    }
}
