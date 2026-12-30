package com.monindo.protocol.ethip.cli.safety;

import com.monindo.protocol.ethip.CipException;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.EthipTimeoutException;
import com.monindo.protocol.ethip.cli.Ascii;
import com.monindo.protocol.ethip.cli.config.SiteProfile;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Text;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Every change goes through this gate, in this order: the read-only lock, the plan, {@code --dry-run}, the
 * confirmation, the send and the audit line. There is no other way to send a change.
 */
public final class SafetyGate {

    /** What sends one change. */
    @FunctionalInterface
    public interface Sender {
        /** Sends the change and waits for the answer. */
        void send(Change change);
    }

    private final Context context;
    private final String command;

    /** The gate of one command. */
    public SafetyGate(Context context, String command) {
        this.context = Objects.requireNonNull(context, "context");
        this.command = Objects.requireNonNull(command, "command");
    }

    /** For a run of an agent: every change must be a write that the site profile lists. */
    private void agentOnly(List<Change> plan) {
        if (!context.host().agent()) {
            return;
        }
        List<String> allowed = context.session().profile().map(SiteProfile::writable).orElse(List.of());
        for (Change c : plan) {
            String wanted = Ascii.lower(c.device() + " " + c.target());
            if (!c.service().equals("write") || allowed.stream().noneMatch(a -> wanted.equals(grant(a)))) {
                throw new CliException(ExitCode.REFUSED, "refused: " + Text.oneLine(c.device() + " " + c.target())
                        + " is not in the mcp.writable list of the site profile. Nothing was sent.");
            }
        }
    }

    /** A {@code DEVICE NAME} entry of the list, with the alias of its device replaced, or {@code null}. */
    private String grant(String entry) {
        String e = entry.strip();
        int space = e.lastIndexOf(' ');
        return space < 0 ? null : Ascii.lower(context.session().device(e.substring(0, space).strip(),
                OptionalInt.empty()) + " " + e.substring(space + 1));
    }

    /** Refuses at once when a read-only lock is set. */
    public void checkAllowed() {
        context.session().readOnlyReason().ifPresent(why -> {
            throw new CliException(ExitCode.REFUSED, "refused: read-only, because " + why + ". Nothing was sent.");
        });
    }

    /**
     * Sends the changes of a plan.
     *
     * @return {@code false} for {@code --dry-run}: the plan was printed to standard error and nothing was sent
     */
    public boolean apply(List<Change> plan, Sender sender) {
        checkAllowed();
        agentOnly(plan);
        if (context.options().dryRun()) {
            for (Change c : plan) {
                context.diagnostic("dry run: would " + describe(c));
            }
            return false;
        }
        confirm(plan);
        context.session().audit().open();
        for (int i = 0; i < plan.size(); i++) {
            Change c = plan.get(i);
            try {
                sender.send(c);
            } catch (EthipException e) {
                record(c, failure(e), plan, i, true);
                throw e;
            } catch (java.util.concurrent.CompletionException e) {
                record(c, e.getCause() instanceof EthipException x ? failure(x) : "failed", plan, i, true);
                throw e;
            }
            record(c, "ok", plan, i, false);
        }
        return true;
    }

    /** Sends one change of a plan that {@link #confirm} confirmed, and writes its audit line. */
    public void send(Change change, Sender sender) {
        checkAllowed();
        List<Change> plan = List.of(change);
        agentOnly(plan);
        context.session().audit().open();
        try {
            sender.send(change);
        } catch (EthipException e) {
            record(change, failure(e), plan, 0, true);
            throw e;
        } catch (java.util.concurrent.CompletionException e) {
            // As in apply: the request can be in the device, so the trail has it.
            record(change, e.getCause() instanceof EthipException x ? failure(x) : "failed", plan, 0, true);
            throw e;
        }
        record(change, "ok", plan, 0, false);
    }

    /**
     * Puts back a value that this command changed, as a plan that {@link #confirm} confirmed. A value that is not put
     * back is worse than a missing audit line, so the request goes out also when the trail cannot be written.
     *
     * @return {@code false} when the audit trail does not have the line
     */
    public boolean restore(Change change, Sender sender) {
        checkAllowed();
        try {
            sender.send(change);
        } catch (EthipException e) {
            written(change, failure(e));
            throw e;
        } catch (java.util.concurrent.CompletionException e) {
            written(change, e.getCause() instanceof EthipException x ? failure(x) : "failed");
            throw e;
        }
        return written(change, "ok");
    }

    private boolean written(Change change, String result) {
        try {
            record(change, result, List.of(change), 0, false);
            return true;
        } catch (CliException e) {
            context.diagnostic("warning: " + e.getMessage());
            return false;
        }
    }

    /** Asks the user to confirm a plan, unless {@code --yes} is given. */
    public void confirm(List<Change> plan) {
        agentOnly(plan);
        if (context.options().yes() && !context.host().agent()) {
            return;
        }
        String question = (plan.size() == 1 ? describe(plan.get(0))
                : plan.size() + " changes, the first: " + describe(plan.get(0))) + ". Send?";
        Optional<Boolean> answer = context.host().confirmer().ask(List.copyOf(plan), question);
        if (answer.isEmpty()) {
            throw new CliException(ExitCode.REFUSED, "refused: no terminal can confirm the change. Give --yes to "
                    + "confirm it, or --dry-run to see it. Nothing was sent.");
        }
        if (!answer.get()) {
            throw new CliException(ExitCode.REFUSED, "not confirmed. Nothing was sent.");
        }
    }

    /** One change in words, with device text escaped. */
    public static String describe(Change c) {
        return Text.oneLine(c.service() + " " + c.target() + " on " + c.device()
                + (c.value() == null ? "" : ", value " + c.value())
                + (c.before() == null ? "" : ", value before " + c.before()));
    }

    private void record(Change c, String result, List<Change> plan, int index, boolean failed) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("via", context.host().via());
        line.put("command", command);
        line.put("site", context.session().profile().map(p -> (Object) p.name()).orElse(null));
        line.put("device", c.device());
        line.put("service", c.service());
        line.put("target", c.target());
        line.put("before", c.before());
        line.put("sent", c.value());
        line.put("result", result);
        try {
            context.session().audit().record(line);
        } catch (IOException e) {
            int sent = failed ? index : index + 1;
            throw new CliException(ExitCode.INTERNAL, "the audit trail " + context.session().audit().file()
                    + " cannot be written: " + Text.oneLine(e.getMessage()) + ". Changes sent before the stop: " + sent
                    + " of " + plan.size() + ".");
        }
    }

    static String failure(EthipException e) {
        if (e instanceof EthipTimeoutException) {
            return "timeout";
        }
        if (e instanceof CipException c) {
            return "cip:" + c.status().general();
        }
        return e.getClass().getSimpleName().replace("Exception", "").toLowerCase(Locale.ROOT);
    }
}
