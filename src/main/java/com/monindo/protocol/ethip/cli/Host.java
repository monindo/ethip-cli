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
 */
public record Host(Map<String, String> environment, Path home, String os, Confirmer confirmer, Clock clock,
        Path directory, InputStream stdin, String via) {

    /** Checks and copies the values. */
    public Host {
        environment = Map.copyOf(environment);
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(os, "os");
        Objects.requireNonNull(confirmer, "confirmer");
        Objects.requireNonNull(clock, "clock");
        directory = directory.toAbsolutePath();
        Objects.requireNonNull(stdin, "stdin");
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
        return new Host(environment, home, os, confirmation, clock, directory, stdin, "mcp");
    }

    /** The host of a change that a person asks for in the web explorer: the page confirms it. */
    public Host forPage(Confirmer confirmation) {
        return new Host(environment, home, os, confirmation, clock, directory, stdin, "ui");
    }

    /** Whether an AI agent asks for the run. */
    public boolean agent() {
        return via.equals("mcp");
    }

    /** This host with another standard input. */
    public Host withStdin(InputStream in) {
        return new Host(environment, home, os, confirmer, clock, directory, in, via);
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
