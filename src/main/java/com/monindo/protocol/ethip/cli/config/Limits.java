package com.monindo.protocol.ethip.cli.config;

import java.time.Duration;

/** The limits of the CLI. A limit that is reached is reported, never cut silently. */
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
    /** Shortest period of a source. */
    public static final Duration MIN_SOURCE_PERIOD = Duration.ofSeconds(1);

    private Limits() {
    }
}
