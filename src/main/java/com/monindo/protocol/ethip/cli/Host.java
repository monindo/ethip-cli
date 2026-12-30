package com.monindo.protocol.ethip.cli;

import com.monindo.protocol.ethip.cli.safety.Confirmer;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The computer that a run is on: environment, home directory, operating system, the person who confirms, the clock
 * and the current directory. Tests give another one.
 *
 * @param environment the environment variables
 * @param home the home directory
 * @param os the name of the operating system
 * @param confirmer who answers a confirmation question
 * @param clock the clock
 * @param directory the current directory
 * @param stdin the standard input
 * @param via who asks for the run, as the audit trail names it: {@code cli}, {@code mcp} or {@code ui}
 * @param stop what stops the run while the process goes on; empty when only the end of the process stops it
 * @param progress gets the steps of a long run
 * @param lock why each run on this host is read-only, or empty: it never goes into a file, as an option would
 */
public record Host(Map<String, String> environment, Path home, String os, Confirmer confirmer, Clock clock,
        Path directory, InputStream stdin, String via, Optional<StopSignal> stop, Progress progress,
        Optional<String> lock) {

    /** Checks and copies the values. */
    public Host {
        environment = Map.copyOf(environment);
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(os, "os");
        Objects.requireNonNull(confirmer, "confirmer");
        Objects.requireNonNull(clock, "clock");
        directory = directory.toAbsolutePath();
        Objects.requireNonNull(stdin, "stdin");
        Objects.requireNonNull(stop, "stop");
        Objects.requireNonNull(progress, "progress");
        Objects.requireNonNull(lock, "lock");
    }

    /** A host whose runs stop with the process. */
    public Host(Map<String, String> environment, Path home, String os, Confirmer confirmer, Clock clock,
            Path directory, InputStream stdin, String via) {
        this(environment, home, os, confirmer, clock, directory, stdin, via, Optional.empty(), Progress.NONE,
                Optional.empty());
    }

    /** A host of a person: standard input of the process. */
    public Host(Map<String, String> environment, Path home, String os, Confirmer confirmer, Clock clock,
            Path directory) {
        this(environment, home, os, confirmer, clock, directory, System.in, "cli");
    }

    /**
     * The host of a run that an AI agent asks for: its changes pass only for the tags of the {@code mcp.writable}
     * list, and {@code confirmation} answers in place of a terminal.
     */
    public Host forAgent(Confirmer confirmation) {
        return new Host(environment, home, os, confirmation, clock, directory, stdin, "mcp", stop, progress, lock);
    }

    /**
     * The host of a job of the web page: the page confirms its changes, stops it and shows its
     * steps, and it has no standard input.
     */
    public Host forPage(Confirmer confirmation, StopSignal signal, Progress steps) {
        return new Host(environment, home, os, confirmation, clock, directory, InputStream.nullInputStream(), "ui",
                Optional.of(signal), steps, lock);
    }

    /** Whether an AI agent asks for the run. */
    public boolean agent() {
        return via.equals("mcp");
    }

    /** This host with another standard input. */
    public Host withStdin(InputStream in) {
        return new Host(environment, home, os, confirmer, clock, directory, in, via, stop, progress, lock);
    }

    /** This host with another current directory. */
    public Host withDirectory(Path current) {
        return new Host(environment, home, os, confirmer, clock, current, stdin, via, stop, progress, lock);
    }

    /** This host with a read-only lock for each run, or without one when {@code why} is {@code null}. */
    public Host withLock(String why) {
        return new Host(environment, home, os, confirmer, clock, directory, stdin, via, stop, progress,
                Optional.ofNullable(why));
    }

    /** The real computer. */
    public static Host system() {
        return new Host(System.getenv(), Path.of(System.getProperty("user.home", ".")),
                System.getProperty("os.name", "unknown"), Confirmer.terminal(), Clock.systemUTC(), Path.of(""));
    }

    /** An environment variable, empty when it is not set or has no value. */
    public Optional<String> env(String name) {
        String v = environment.get(name);
        return v == null || v.isEmpty() ? Optional.empty() : Optional.of(v);
    }

    /** Whether the system is macOS. */
    public boolean macOs() {
        return os.toLowerCase(Locale.ROOT).startsWith("mac");
    }

    /** Whether the system is Windows. */
    public boolean windows() {
        return os.toLowerCase(Locale.ROOT).startsWith("windows");
    }
}
