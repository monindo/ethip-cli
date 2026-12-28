package com.monindo.protocol.ethip.cli;

/** Gets the steps of a long run as data, for a job of the web page. A run at the command line has none. */
@FunctionalInterface
public interface Progress {

    /** Takes no step. */
    Progress NONE = (step, outcome, done, total) -> { };

    /**
     * One step ended.
     *
     * @param step the name of the step, for example a device or a check
     * @param outcome the result in one word or a short text, or {@code null}
     * @param done the number of steps that ended
     * @param total the number of all steps, or 0 when nobody knows it
     */
    void step(String step, String outcome, int done, int total);
}
