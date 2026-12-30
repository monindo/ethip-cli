package com.monindo.protocol.ethip.cli.config;

import java.time.Duration;
import java.util.List;

/**
 * The limits of the CLI. A limit that is reached is reported, never cut silently. {@link #ROWS} is what
 * {@code ethip describe} shows.
 */
public final class Limits {

    /** Size of the audit trail file before it rotates. */
    public static final long AUDIT_BYTES = 10L << 20;
    /** Number of old audit files that are kept. */
    public static final int AUDIT_FILES = 5;
    /** Size of a profile, a points file or a tag list file. */
    public static final long FILE_BYTES = 4L << 20;
    /** Default wait of a discovery. */
    public static final Duration DISCOVER_WAIT = Duration.ofSeconds(3);
    /** Longest slot number of a chassis scan. */
    public static final int MAX_SLOT = 255;
    /** Most values of one write. */
    public static final int MAX_WRITE_VALUES = 500;
    /** Most data names of one read or watch. */
    public static final int MAX_NAMES = 200;
    /** Shortest period of a watch. */
    public static final Duration MIN_PERIOD = Duration.ofMillis(100);

    /** Size of a {@code serve} configuration file. */
    public static final int MAX_CONFIG_BYTES = 1 << 20;
    /** Most tags and assemblies of one {@code serve} configuration. */
    public static final int MAX_SERVE_ITEMS = 1_000;
    /** Most bytes that a source gives: script output, file or HTTP body. */
    public static final int MAX_SOURCE_BYTES = 64 << 10;
    /** Most scripts that run for writes at the same time. */
    public static final int MAX_WRITE_SCRIPTS = 4;
    /** Most addresses or networks of one allow-list option. */
    public static final int MAX_ALLOWED_NETWORKS = 32;
    /** Shortest period of a source. */
    public static final Duration MIN_SOURCE_PERIOD = Duration.ofSeconds(1);

    /**
     * One limit, for the reference.
     *
     * @param item what is limited
     * @param defaultValue the default, or the fixed value
     * @param range the values that an option can give; empty when the limit is fixed
     */
    public record Row(String item, String defaultValue, String range) {
    }

    /** The limits, in the order of the reference page. */
    public static final List<Row> ROWS = List.of(
            new Row("`--timeout` (time to wait for an answer)", "3s", "100ms to 60s"),
            new Row("`discover --wait`", "3s", "up to 60s"),
            new Row("slots of one `chassis`", "17", "1 to 256"),
            new Row("names of one `read` or `watch`", "200", ""),
            new Row("`watch --poll`", "1s", "100ms or more"),
            new Row("values of one `write`", "500", ""),
            new Row("`io --rpi`", "100ms", "1ms to 10s"),
            new Row("`io --duration`", "10s", "up to 1h"),
            new Row("steps of one checkout plan", "500", ""),
            new Row("`within` of a checkout step", "0s", "up to 60s"),
            new Row("elements of one tag of `sim`", "10000", ""),
            new Row("size of a site profile, a tag list or a snapshot", "4 MiB", ""),
            new Row("tasks that wait or run at the same time in the page of `ui`", "32", ""),
            new Row("tasks of the page of `ui` that run until they are stopped", "8",
                    "12h each, 24h for `sim` and `serve`"),
            new Row("time to confirm a change in the page of `ui`", "5m", ""),
            new Row("time without an open page before `ui --idle` stops it", "no limit", "10s to 30d"),
            new Row("time that a change of site waits for the tasks that it stops", "10s", ""),
            new Row("last sites and devices that the page of `ui` remembers", "8", ""),
            new Row("size of the memory of the page, `ui.json`", "1 MiB", ""),
            new Row("description of a site profile", "", "1 to 200 characters"),
            new Row("files that one session of `ui` takes from the browser", "32", ""),
            new Row("size of one of these files", "4 MiB", ""),
            new Row("size of a checkout plan or a `serve` configuration", "1 MiB", ""),
            new Row("names of each option of one `probe`", "20", ""),
            new Row("names of one `probe-write`", "20", ""),
            new Row("text of a value that `probe-write` changes", "20000 characters", ""),
            new Row("audit trail", "10 MiB, 5 old files", ""),
            new Row("tags and assemblies of one `serve` configuration", "1000", ""),
            new Row("`serve` source `every`", "10s", "1s or more"),
            new Row("`serve` `exec`, `http` and `on-write` timeout", "5s", "up to 50s"),
            new Row("programs of `serve` for writes at the same time", "4", ""),
            new Row("output of a `serve` source", "64 KiB", ""),
            new Row("addresses of one `--allow-write` or `--metrics-allow-from`", "32", ""),
            new Row("`mcp`: names of one `read`, seconds and polls of one `watch`", "100, 300 and 1000", ""),
            new Row("`mcp`: size of a result before it goes to a file", "256 KiB", ""));

    private Limits() {
    }
}
