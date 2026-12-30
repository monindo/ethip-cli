package com.monindo.protocol.ethip.cli.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * The settings of the session, which are global options of each command. A page can change them for this run. The
 * read-only lock is not here: a page never opens it.
 *
 * @param site the site profile; empty for no site; {@code null} for the site that a command takes by itself. The
 *        page gives a name or the empty text, so that its site never changes behind the person
 * @param broadcast the broadcast address, or {@code null}
 * @param originator the originator identity, or {@code null}
 * @param timeout the time to wait for an answer, or {@code null}
 * @param anomalyReports whether protocol anomalies are reported
 */
public record Settings(String site, String broadcast, String originator, String timeout, boolean anomalyReports) {

    /** The settings as global options. */
    public List<String> globals() {
        List<String> g = new ArrayList<>();
        add(g, "--site", site);
        add(g, "--broadcast", broadcast);
        add(g, "--originator", originator);
        add(g, "--timeout", timeout);
        if (anomalyReports) {
            g.add("--anomaly-reports");
        }
        return g;
    }

    private static void add(List<String> g, String option, String value) {
        if (value != null) {
            g.add(option + "=" + value);
        }
    }
}
