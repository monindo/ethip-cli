package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/** Sends a plan that writes earlier values back, and knows what it did not send when it stops in the middle. */
final class WriteBack {

    private final List<Change> plan;
    private final List<Change> back = new ArrayList<>();
    private boolean started;
    private boolean complete;
    private boolean sent;
    private String reason = "the command stopped";

    WriteBack(List<Change> plan) {
        this.plan = List.copyOf(plan);
    }

    /**
     * Sends the plan through the safety gate.
     *
     * @param gate the gate
     * @param sender sends one change
     * @param result writes the result, also after a failure. A refusal before the first request has no result:
     *     nothing changed
     */
    void apply(SafetyGate gate, SafetyGate.Sender sender, Consumer<WriteBack> result) {
        try {
            sent = !plan.isEmpty() && gate.apply(plan, c -> {
                started = true;
                sender.send(c);
                back.add(c);
            });
            complete = true;
        } catch (CompletionException e) {
            reason = e.getCause() == null ? e.getMessage() : e.getCause().getMessage();
            throw e;
        } catch (EthipException e) {
            reason = e.getMessage();
            throw e;
        } catch (CliException e) {
            reason = e.getMessage();
            throw e;
        } finally {
            if (complete || started) {
                result.accept(this);
            }
        }
    }

    /** Whether the complete plan was sent. */
    boolean sent() {
        return sent;
    }

    /** Whether one change was sent, in words. */
    String sent(Change change) {
        return sent || back.stream().anyMatch(b -> b == change) ? "yes" : complete ? "no (dry run)" : "no";
    }

    /** The values that are not back after a failure. */
    List<Object> notRestored() {
        return complete ? List.of() : plan.stream().filter(c -> back.stream().noneMatch(b -> b == c))
                .map(c -> (Object) BaseCommand.map("device", c.device(), "target", c.target(), "before", c.value(),
                        "reason", reason)).toList();
    }
}
