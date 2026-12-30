package com.monindo.protocol.ethip.cli.ui;

import com.monindo.protocol.ethip.cli.Host;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Opens the page in the default browser. The address holds the keys of the session, and other users of the computer
 * can list the arguments of a process: the browser gets the name of a private file, which leads to the address.
 */
public final class Browser implements AutoCloseable {

    /** The file that the browser opens. */
    static final String FILE = "open.html";

    /** Starts the program that opens the file, in the directory of the file. */
    @FunctionalInterface
    public interface Starter {

        /** Starts the program. */
        void start(ProcessBuilder program) throws IOException;
    }

    private final Path dir;

    private Browser(Path dir) {
        this.dir = dir;
    }

    /**
     * Opens an address.
     *
     * @param host the computer
     * @param state the state directory of the CLI
     * @param address the address of the page
     * @param starter starts the program
     * @return the object that deletes the file, once the page is open
     * @throws IOException if the file cannot be written or the program cannot start
     */
    public static Browser open(Host host, Path state, URI address, Starter starter) throws IOException {
        SecureFiles.directories(state);
        // A new directory with the mode 0700 for each run.
        Browser b = new Browser(Files.createTempDirectory(state, "ui-"));
        try {
            SecureFiles.write(b.dir.resolve(FILE), "<!DOCTYPE html><html lang=\"en\"><meta charset=\"utf-8\">"
                    + "<meta http-equiv=\"refresh\" content=\"0;url=" + address + "\"><title>ethip</title></html>\n");
            starter.start(program(host).directory(b.dir.toFile()));
            return b;
        } catch (IOException e) {
            b.close();
            throw e;
        }
    }

    private static ProcessBuilder program(Host host) {
        ProcessBuilder program;
        if (host.macOs()) {
            program = new ProcessBuilder("/usr/bin/open", FILE);
        } else if (host.windows()) {
            program = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", FILE);
        } else {
            program = new ProcessBuilder("xdg-open", FILE);
        }
        // The browser can get the output of the program as its own. Nobody reads a pipe: the browser would stop when
        // the pipe is full, and its next line after the end of this run would fail.
        return program.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
    }

    /** Deletes the file. */
    @Override
    public void close() {
        try {
            Files.deleteIfExists(dir.resolve(FILE));
            Files.deleteIfExists(dir);
        } catch (IOException e) {
            // The directory is private, and the keys in the file end with the run.
        }
    }
}
