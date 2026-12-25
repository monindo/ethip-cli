package com.monindo.protocol.ethip.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.TestSite;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** The allow-lists of {@code sim} and of the metrics of {@code serve}. */
@Timeout(90)
class AllowListTest {

    @TempDir
    private Path dir;

    private TestSite site;

    @BeforeEach
    void start() throws IOException {
        site = new TestSite(dir);
        Files.writeString(dir.resolve("tags.csv"), "name,type,count\nCounter,DINT,1\n");
        Files.writeString(dir.resolve("serve.yaml"), """
                device: { vendor-id: 65534, serial: 1, name: Test }
                network: { bind: 127.0.0.1, port: 0 }
                tags:
                  - { name: Counter, type: DINT }
                """);
    }

    @AfterEach
    void stop() {
        site.close();
    }

    @Test
    void theSimulatorRefusesWritesByDefault() throws Exception {
        assertThat(write(List.of(), List.of())).isEqualTo(4);
    }

    @Test
    void theSimulatorAcceptsTheListedClientOnly() throws Exception {
        assertThat(write(List.of(), List.of("--allow-write", "127.0.0.1"))).isZero();
        assertThat(write(List.of(), List.of("--allow-write", "192.0.2.1", "--allow-write", "127.0.0.0/8")))
                .isZero();
        assertThat(write(List.of(), List.of("--allow-write", "192.0.2.0/24"))).isEqualTo(4);
    }

    @Test
    void theReadOnlyLockWinsOverTheList() throws Exception {
        assertThat(write(List.of("--read-only"), List.of("--allow-write", "127.0.0.1"))).isEqualTo(4);
    }

    @Test
    void aWrongListIsAUsageError() throws IOException {
        assertThat(sim("--allow-write", "host.example").code()).isEqualTo(2);
        assertThat(sim("--allow-write", "127.0.0.1/33").code()).isEqualTo(2);
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 33; i++) {
            many.add("--allow-write");
            many.add("192.0.2." + i);
        }
        assertThat(sim(many.toArray(String[]::new)).code()).isEqualTo(2);
    }

    @Test
    void metricsOffLoopbackNeedAList() throws IOException {
        CliRun open = serve("--metrics", "0.0.0.0:" + freePort());
        assertThat(open.code()).isEqualTo(2);
        assertThat(open.err()).contains("--metrics-allow-from");
        assertThat(serve("--metrics-allow-from", "127.0.0.1").code()).isEqualTo(2);
        assertThat(serve("--metrics", "127.0.0.1:" + freePort(), "--metrics-allow-from", "nobody").code())
                .isEqualTo(2);
        CliRun listed = serve("--metrics", "127.0.0.1:" + freePort(), "--metrics-allow-from", "192.0.2.0/24");
        assertThat(listed.code()).as(listed.err()).isZero();
    }

    private CliRun serve(String... options) {
        List<String> args = new ArrayList<>(List.of("serve", "serve.yaml", "--duration", "200ms"));
        args.addAll(List.of(options));
        return site.run(args.toArray(String[]::new));
    }

    private CliRun sim(String... options) throws IOException {
        List<String> args = new ArrayList<>(List.of("--originator", "65534:1", "sim", "--tags", "tags.csv",
                "--bind", "127.0.0.1:" + freePort(), "--duration", "200ms"));
        args.addAll(List.of(options));
        return site.run(args.toArray(String[]::new));
    }

    /** Starts a simulator, writes its tag once and returns the exit code of the write. */
    private int write(List<String> global, List<String> options) throws Exception {
        int port = freePort();
        List<String> args = new ArrayList<>(global);
        args.addAll(List.of("--originator", "65534:1", "sim", "--tags", "tags.csv", "--bind", "127.0.0.1:" + port,
                "--duration", "3s"));
        args.addAll(options);
        CompletableFuture<CliRun> sim = CompletableFuture.supplyAsync(() -> site.run(args.toArray(String[]::new)));
        awaitListening(port);
        int code = site.run("--yes", "write", "127.0.0.1:" + port, "Counter", "5").code();
        CliRun end = sim.get(30, TimeUnit.SECONDS);
        assertThat(end.code()).as(end.err()).isZero();
        return code;
    }

    private static void awaitListening(int port) throws InterruptedException {
        for (int i = 0; i < 250; i++) {
            try (Socket s = new Socket(InetAddress.getLoopbackAddress(), port)) {
                return;
            } catch (IOException e) {
                Thread.sleep(20);
            }
        }
        throw new AssertionError("the simulator does not listen");
    }

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return s.getLocalPort();
        }
    }
}
