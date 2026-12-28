package com.monindo.protocol.ethip.cli.safety;

import com.monindo.protocol.ethip.cli.Ascii;
import java.io.Console;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Asks a person to confirm a change, on the terminal and not on standard input: a pipe or a script cannot answer. With
 * no terminal, the answer is empty and the change needs {@code --yes}.
 */
@FunctionalInterface
public interface Confirmer {

    /**
     * Asks one question.
     *
     * @param question the question, on one line
     * @return {@code true} for yes, {@code false} for any other answer, or empty when no terminal can ask
     */
    Optional<Boolean> ask(String question);

    /**
     * Asks to confirm a plan. A terminal asks the question; a confirmer that can show every change uses the plan.
     *
     * @param plan all the changes, in the order in which they are sent
     * @param question the question, on one line; of a plan with several changes, it names the first only
     * @return the answer, as {@link #ask(String)} gives it
     */
    default Optional<Boolean> ask(List<Change> plan, String question) {
        return ask(question);
    }

    /**
     * Confirms one question that a person approved before, and no other one. The question holds the change and the
     * value before it: another question means another change.
     *
     * @param approved the question that the person approved
     * @param other    set to {@code true} when the command asks something else
     * @return the confirmer
     */
    static Confirmer only(String approved, AtomicBoolean other) {
        return question -> {
            boolean same = question.equals(approved);
            other.set(!same);
            return Optional.of(same);
        };
    }

    /** The terminal of the process ({@link System#console()}). */
    static Confirmer terminal() {
        return new Confirmer() {
            @Override
            public Optional<Boolean> ask(String question) {
                Console console = System.console();
                if (console == null) {
                    return Optional.empty();
                }
                String answer = console.readLine("%s", question + " [yes/no] ");
                return Optional.of(yes(answer));
            }

        };
    }

    /** Whether an answer is yes: {@code yes} or {@code y}, in any case. */
    static boolean yes(String answer) {
        if (answer == null) {
            return false;
        }
        String a = Ascii.lower(answer.strip());
        return a.equals("yes") || a.equals("y");
    }
}
