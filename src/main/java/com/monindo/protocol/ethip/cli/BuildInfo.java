package com.monindo.protocol.ethip.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;

/**
 * The versions that the build wrote into the CLI: its own, and those of the libraries that it was built with.
 *
 * @param cli the version of the CLI
 * @param common the version of ethip-common
 * @param client the version of ethip-client
 * @param server the version of ethip-server
 */
public record BuildInfo(String cli, String common, String client, String server) {

    private static final String RESOURCE = "build.properties";

    /** Reads the versions from the resource that the build wrote. */
    public static BuildInfo load() {
        Properties p = new Properties();
        try (InputStream in = BuildInfo.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("the resource " + RESOURCE + " is missing from the CLI");
            }
            p.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + RESOURCE, e);
        }
        return new BuildInfo(p.getProperty("cli", "unknown"), p.getProperty("common", "unknown"),
                p.getProperty("client", "unknown"), p.getProperty("server", "unknown"));
    }

    /** The runtime: Java and its version, the operating system and the architecture. */
    public static String runtime() {
        return "Java " + Runtime.version() + " (" + System.getProperty("java.vm.name", "unknown") + "), "
                + System.getProperty("os.name", "unknown") + " " + System.getProperty("os.arch", "unknown");
    }
}
