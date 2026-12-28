package com.monindo.protocol.ethip.cli.serve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.TestSite;
import com.sun.net.httpserver.HttpServer;
import com.monindo.protocol.ethip.cli.resolve.SharedAddresses;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** {@code serve} on loopback: sources, writes, scripts, kept values and errors. */
@DisabledOnOs(OS.WINDOWS)
class ServeTest {

    private static final String HEAD = """
            device: { vendor-id: 65534, serial: 1, name: Test room }
            network: { bind: 127.0.0.1, port: 0 }
            """;

    @TempDir
    private Path dir;

    private final List<String> warnings = new CopyOnWriteArrayList<>();
    private final List<Map<String, Object>> audit = new CopyOnWriteArrayList<>();
    private TestSite client;

    @BeforeEach
    void start() {
        client = new TestSite(dir);
    }

    @AfterEach
    void stop() {
        client.close();
    }

    private ServeConfig config(String body) throws IOException {
        Path file = dir.resolve("serve.yaml");
        Files.writeString(file, HEAD + body);
        return ServeConfigReader.read(file, SharedAddresses.NONE);
    }

    private Serve serve(ServeConfig config, boolean readOnly) {
        return new Serve(config, Map.of("PATH", "/usr/bin:/bin"), readOnly,
                new Serve.Sinks(m -> { }, warnings::add, e -> { }, audit::add));
    }

    private static String device(Serve serve) {
        return "127.0.0.1:" + serve.address().getPort();
    }

    private String read(Serve serve, String name) {
        CliRun r = client.run("read", device(serve), name);
        assertThat(r.code()).as(r.err()).isZero();
        return r.out().replaceAll("\\s", "");
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).isLessThan(end);
            Thread.sleep(20);
        }
    }

    @Test
    void sourcesFillTagsAndAssemblies() throws Exception {
        Files.writeString(dir.resolve("level.txt"), "1, 2, 3\n");
        Files.write(dir.resolve("block.bin"), new byte[] {1, 2});
        HttpServer web = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        web.createContext("/", exchange -> {
            byte[] body = "{\"a\":[{\"v\":21.5}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        web.start();
        try {
            ServeConfig config = config("""
                    tags:
                      - { name: Fixed, type: INT, source: { value: -5 } }
                      - { name: Script, type: DINT, source: { exec: [/bin/sh, -c, "echo 42"] } }
                      - { name: Levels, type: INT, count: 3, source: { file: level.txt } }
                      - { name: Web, type: REAL, source: { http: "http://127.0.0.1:%d/", pointer: /a/0/v } }
                      - { name: Wave, type: LREAL, source: { generator: ramp, min: 3, max: 9 } }
                      - { name: Piped, type: DINT, source: { stdin: true } }
                      - { name: Broken, type: DINT, status-tag: BrokenOk, source: { exec: [/bin/sh, -c, "exit 3"] } }
                    assemblies:
                      - { instance: 100, size: 2, source: { file: block.bin } }
                      - { instance: 101, size: 2, source: { stdin: true } }
                    """.formatted(web.getAddress().getPort()));
            try (Serve serve = serve(config, false)) {
                String lines = "{\"tag\":\"Piped\",\"value\":9}\n\nnot json\n{\"assembly\":101,\"value\":\"0a0b\"}";
                serve.start(new StdinLines(new ByteArrayInputStream(lines.getBytes(StandardCharsets.UTF_8))));
                await(() -> read(serve, "Script").contains("\"value\":42") && warnings.size() >= 2
                        && read(serve, "Web").contains("21.5") && read(serve, "Piped").contains("\"value\":9"));
                assertThat(read(serve, "Fixed")).contains("\"value\":-5");
                assertThat(read(serve, "Levels")).contains("\"value\":1");
                assertThat(read(serve, "Wave")).contains("\"value\":3.0");
                assertThat(read(serve, "BrokenOk")).contains("false");
                assertThat(client.run("assembly", "get", device(serve), "100").out()).contains("0102");
                await(() -> client.run("assembly", "get", device(serve), "101").out().contains("0a0b"));
                assertThat(warnings).anyMatch(w -> w.contains("Broken") && w.contains("status 3"))
                        .anyMatch(w -> w.startsWith("standard input"));
                assertThat(serve.metrics()).contains("ethip_serve_source_up{name=\"Broken\"} 0")
                        .contains("ethip_serve_source_failures_total{name=\"Broken\"}");
            }
        } finally {
            web.stop(0);
        }
    }

    @Test
    void writesNeedTheAddressAndAWritableItem() throws Exception {
        String tags = """
                tags:
                  - { name: Setpoint, type: REAL, writable: true }
                  - { name: Fixed, type: DINT }
                assemblies:
                  - { instance: 100, size: 2, writable: true }
                """;
        try (Serve serve = serve(config(tags), false)) {
            serve.start(new StdinLines(System.in));
            assertThat(serve.writers()).isEmpty();
            assertThat(client.run("--yes", "write", device(serve), "Setpoint", "2").code()).isEqualTo(4);
        }
        try (Serve serve = serve(config("writes: { allow-from: [192.0.2.0/24] }\n" + tags), false)) {
            serve.start(new StdinLines(System.in));
            assertThat(client.run("--yes", "write", device(serve), "Setpoint", "2").code()).isEqualTo(4);
        }
        String allowed = "writes: { allow-from: [127.0.0.1] }\nstate-dir: kept\n" + tags;
        try (Serve serve = serve(config(allowed), false)) {
            serve.start(new StdinLines(System.in));
            assertThat(client.run("--yes", "write", device(serve), "Setpoint", "2.5").code()).isZero();
            assertThat(client.run("--yes", "write", device(serve), "Fixed", "2").code()).isEqualTo(4);
            assertThat(client.run("--yes", "assembly", "set", device(serve), "100", "beef").code()).isZero();
            await(() -> {
                try {
                    return Files.readString(dir.resolve("kept/values.json")).contains("beef");
                } catch (IOException e) {
                    return false;
                }
            });
        }
        assertThat(audit).anyMatch(l -> l.get("result").equals("accepted") && l.get("target").equals("Setpoint"));
        try (Serve serve = serve(config(allowed), false)) {
            serve.start(new StdinLines(System.in));
            assertThat(read(serve, "Setpoint")).contains("2.5");
            assertThat(client.run("assembly", "get", device(serve), "100").out()).contains("beef");
        }
        try (Serve serve = serve(config(allowed), true)) {
            serve.start(new StdinLines(System.in));
            assertThat(client.run("--yes", "write", device(serve), "Setpoint", "3").code()).isEqualTo(4);
        }
    }

    @Test
    void onWriteRunsBeforeTheAnswer() throws Exception {
        String body = """
                writes: { allow-from: [127.0.0.1] }
                tags:
                  - name: Boost
                    type: DINT
                    writable: true
                    on-write: { exec: [/bin/sh, -c, 'echo "$ETHIP_TAG $ETHIP_VALUE" > out.txt; cat >> out.txt'] }
                  - { name: Refused, type: DINT, writable: true, on-write: { exec: [/bin/sh, -c, "exit 1"] } }
                  - name: Kept
                    type: DINT
                    writable: true
                    on-write: { exec: [/bin/sh, -c, "exit 1"], on-failure: keep }
                """.replace("out.txt", dir.resolve("out.txt").toString());
        try (Serve serve = serve(config(body), false)) {
            serve.start(new StdinLines(System.in));
            assertThat(client.run("--yes", "write", device(serve), "Boost", "7").code()).isZero();
            assertThat(Files.readString(dir.resolve("out.txt"))).startsWith("Boost 7\n")
                    .contains("ethip-cli/serve-write/1");
            assertThat(client.run("--yes", "write", device(serve), "Refused", "7").code()).isEqualTo(4);
            assertThat(read(serve, "Refused")).contains("\"value\":0");
            assertThat(client.run("--yes", "write", device(serve), "Kept", "7").code()).isZero();
            assertThat(read(serve, "Kept")).contains("\"value\":7");
        }
    }

    @Test
    void theCommandChecksAndRuns() throws Exception {
        config("""
                tags:
                  - { name: A, type: DINT, source: { value: 1 } }
                  - { name: B, type: DINT, source: { exec: [/bin/sh, -c, "echo x"] } }
                """);
        CliRun check = client.run("serve", "serve.yaml", "--check");
        assertThat(check.code()).isEqualTo(6);
        assertThat(check.out()).contains("\"B\"");
        CliRun plain = client.run("serve", "serve.yaml", "--duration", "200ms");
        assertThat(plain.code()).as(plain.err()).isZero();
        assertThat(plain.out()).contains("every write is refused");
        assertThat(client.run("serve", "serve.yaml", "--duration", "no").code()).isEqualTo(2);
        assertThat(client.run("serve", "none.yaml").code()).isEqualTo(2);
    }

    @Test
    void theCommandServesMetricsAndReloads() throws Exception {
        String one = "tags: [ { name: A, type: DINT, source: { value: 1 } } ]\n";
        config(one);
        int port = freePort();
        CompletableFuture<CliRun> run = CompletableFuture.supplyAsync(() -> client.run("serve", "serve.yaml",
                "--duration", "8s", "--watch-config", "--metrics", "127.0.0.1:" + port));
        URI metrics = URI.create("http://127.0.0.1:" + port + "/metrics");
        try (HttpClient http = HttpClient.newHttpClient()) {
            await(() -> {
                try {
                    return http.send(HttpRequest.newBuilder(metrics).build(), BodyHandlers.ofString()).body()
                            .contains("ethip_serve_writes_total");
                } catch (IOException e) {
                    return false;
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        // The watcher polls each second: give it time to see each change.
        Thread.sleep(1_200);
        config(one + "state-dir: kept\n");
        Thread.sleep(2_500);
        Files.writeString(dir.resolve("serve.yaml"), "nonsense: [\n");
        CliRun r = run.get(30, TimeUnit.SECONDS);
        assertThat(r.code()).as(r.err()).isZero();
        assertThat(r.out().split("listening on", -1).length).isGreaterThanOrEqualTo(3);
        assertThat(r.err()).contains("reload refused");
        assertThat(client.run("serve", "serve.yaml", "--metrics", "127.0.0.1:" + port).code()).isEqualTo(2);
    }

    @Test
    void aBusyAddressIsAUsageError() throws Exception {
        try (ServerSocket busy = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Files.writeString(dir.resolve("serve.yaml"), HEAD.replace("port: 0", "port: " + busy.getLocalPort())
                    + "tags: [ { name: A, type: DINT } ]\n");
            assertThat(client.run("serve", "serve.yaml", "--duration", "1s").code()).isEqualTo(2);
            config("tags: [ { name: A, type: DINT } ]\n");
            assertThat(client.run("serve", "serve.yaml", "--duration", "1s", "--metrics",
                    "127.0.0.1:" + busy.getLocalPort()).code()).isEqualTo(2);
        }
    }

    @Test
    void generatorsStayInTheirRange() {
        Random random = new Random(1);
        for (ServeConfig.Generator kind : ServeConfig.Generator.values()) {
            var g = new ServeConfig.Source.Generated(kind, 0, 1, 4, Duration.ofSeconds(1));
            for (CipType type : CipType.values()) {
                for (int n = 0; n < 8; n++) {
                    String value = Signals.generate(g, type, n, random);
                    CipData data = Signals.encode(type, 1, List.of(value));
                    assertThat(data.length()).isEqualTo(type.size());
                    assertThat(Signals.decode(type, data)).isNotNull();
                }
            }
        }
        assertThat(Serve.texts(List.of(new BigDecimal("1.50"), true))).containsExactly("1.5", "true");
        assertThatThrownBy(() -> Signals.encode(CipType.DINT, 2, List.of("1")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badSourcesAndStateAreReported() throws Exception {
        Files.writeString(dir.resolve("big.txt"), "x".repeat(70_000));
        Files.createDirectories(dir.resolve("kept"));
        Files.writeString(dir.resolve("kept/values.json"), "not json");
        ServeConfig config = config("""
                state-dir: kept
                tags:
                  - { name: Missing, type: DINT, source: { file: none.txt } }
                  - { name: Big, type: DINT, source: { file: big.txt } }
                  - { name: NoWeb, type: DINT, source: { http: "http://127.0.0.1:1/", timeout: 1s } }
                  - { name: Slow, type: DINT, source: { exec: [/bin/sleep, "5"], timeout: 100ms } }
                  - { name: NoProgram, type: DINT, source: { exec: [no-such-program] } }
                assemblies:
                  - { instance: 1, size: 2, source: { value: "0102" } }
                  - { instance: 2, size: 2, source: { exec: [/bin/sh, -c, "echo zz"] } }
                  - { instance: 3, size: 2, source: { exec: [/bin/sh, -c, "echo 01"] } }
                """);
        try (Serve serve = serve(config, false)) {
            assertThat(serve.check()).containsExactly("Missing", "Big", "NoWeb", "Slow", "NoProgram",
                    "assembly/2", "assembly/3");
            serve.start(new StdinLines(System.in));
            assertThat(warnings).anyMatch(w -> w.contains("state file"));
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return s.getLocalPort();
        }
    }

    @Test
    void aWrongFileSaysWhereItIsWrong() throws Exception {
        for (String body : List.of(
                "tags: []\n",
                "tags: [ { name: A } ]\n",
                "tags: [ { name: A, type: NOPE } ]\n",
                "tags: [ { name: 'a b', type: DINT } ]\n",
                "tags: [ { name: A, type: DINT }, { name: a, type: DINT } ]\n",
                "tags: [ { name: A, type: DINT, colour: red } ]\n",
                "tags: [ { name: A, type: DINT, on-write: { exec: [x] } } ]\n",
                "tags: [ { name: A, type: DINT, writable: true, source: { file: x } } ]\n",
                "tags: [ { name: A, type: DINT, status-tag: B } ]\n",
                "tags: [ { name: A, type: DINT, status-tag: A, source: { value: 1 } } ]\n",
                "tags: [ { name: A, type: DINT, source: {} } ]\n",
                "tags: [ { name: A, type: DINT, source: { exec: [] } } ]\n",
                "tags: [ { name: A, type: DINT, source: { file: x, every: 1ms } } ]\n",
                "tags: [ { name: A, type: DINT, source: { exec: [x], timeout: 2m } } ]\n",
                "tags: [ { name: A, type: DINT, source: { http: 'ftp://x/' } } ]\n",
                "tags: [ { name: A, type: DINT, source: { http: 'http://x/', pointer: a } } ]\n",
                "tags: [ { name: A, type: DINT, source: { generator: square } } ]\n",
                "tags: [ { name: A, type: DINT, source: { generator: sine, min: 2, max: 1 } } ]\n",
                "tags: [ { name: A, type: DINT, source: { generator: sine, min: x } } ]\n",
                "tags: [ { name: A, type: DINT, writable: true, on-write: { exec: [x], on-failure: no } } ]\n",
                "assemblies: [ { instance: 1, size: 1, source: { generator: sine } } ]\n",
                "assemblies: [ { instance: 1, size: 1 }, { instance: 1, size: 1 } ]\n",
                "writes: { allow-from: [ somewhere ] }\ntags: [ { name: A, type: DINT } ]\n",
                "writes: { allow-from: [ 127.0.0.1/99 ] }\ntags: [ { name: A, type: DINT } ]\n")) {
            assertThatThrownBy(() -> config(body)).as(body).isInstanceOf(CliException.class)
                    .hasMessageContaining("serve.yaml");
        }
        assertThatThrownBy(() -> serve(config("tags: [ { name: A, type: DINT, source: { value: x } } ]\n"), false))
                .isInstanceOf(CliException.class);
        Files.writeString(dir.resolve("serve.yaml"), "network: { bind: 127.0.0.1 }\n");
        assertThatThrownBy(() -> ServeConfigReader.read(dir.resolve("serve.yaml"),
                SharedAddresses.NONE)).hasMessageContaining("device");
    }

    @Test
    void aProgramThatDoesNotReadItsInputIsStopped() throws Exception {
        long t0 = System.nanoTime();
        CompletableFuture<Scripts.Result> run = CompletableFuture.supplyAsync(() -> {
            try {
                return Scripts.run(List.of("/bin/sh", "-c", "sleep 8"), Map.of("PATH", "/usr/bin:/bin"),
                        new byte[1 << 20], Duration.ofMillis(300), 100);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(run.get(20, TimeUnit.SECONDS).timedOut()).isTrue();
        assertThat(Duration.ofNanos(System.nanoTime() - t0)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void aProgramReadsAllOfALargeInput() throws Exception {
        Scripts.Result r = Scripts.run(List.of("/bin/sh", "-c", "wc -c"), Map.of("PATH", "/usr/bin:/bin"),
                new byte[1 << 20], Duration.ofSeconds(20), 100);
        assertThat(r.ok()).isTrue();
        assertThat(r.text().strip()).isEqualTo("1048576");
    }

    @Test
    void aBadLineDoesNotEndTheInput() throws Exception {
        ServeConfig config = config("tags: [ { name: Piped, type: DINT, source: { stdin: true } } ]\n");
        try (Serve serve = serve(config, false)) {
            String lines = "{\"tag\":\"Piped\",\"value\":1e99999999999}\n{\"tag\":\"Piped\",\"value\":1e999999999}\n"
                    + "{\"tag\":\"Piped\",\"value\":9}\n";
            serve.start(new StdinLines(new ByteArrayInputStream(lines.getBytes(StandardCharsets.UTF_8))));
            await(() -> read(serve, "Piped").contains("\"value\":9"));
            assertThat(warnings).hasSize(2).allMatch(w -> w.startsWith("standard input"));
        }
    }

    @Test
    void aDamagedStateFileGivesTheConfiguredValues() throws Exception {
        Path state = Files.createDirectory(dir.resolve("state"));
        Files.setPosixFilePermissions(state, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
        com.monindo.protocol.ethip.cli.config.SecureFiles.write(state.resolve("values.json"),
                "{\"schema\":\"ethip-cli/serve-state/1\",\"values\":{\"A\":\"07000000\",\"B\":\"zzzzzzzz\"}}");
        ServeConfig config = config("""
                state-dir: state
                writes: { allow-from: [ 127.0.0.1 ] }
                tags:
                  - { name: A, type: DINT, writable: true }
                  - { name: B, type: DINT, writable: true }
                """);
        try (Serve serve = serve(config, false)) {
            serve.start(new StdinLines(System.in));
            assertThat(read(serve, "A")).contains("\"value\":0");
            assertThat(warnings).anyMatch(w -> w.contains("state file"));
        }
    }

    @Test
    void aReloadKeepsStandardInput() throws Exception {
        ServeConfig config = config("tags: [ { name: Piped, type: DINT, source: { stdin: true } } ]\n");
        try (java.io.PipedOutputStream out = new java.io.PipedOutputStream()) {
            StdinLines in = new StdinLines(new java.io.PipedInputStream(out));
            try (Serve first = serve(config, false)) {
                first.start(in);
                line(out, 1);
                await(() -> read(first, "Piped").contains("\"value\":1"));
            }
            line(out, 2);
            try (Serve second = serve(config, false)) {
                second.start(in);
                await(() -> read(second, "Piped").contains("\"value\":2"));
                line(out, 3);
                await(() -> read(second, "Piped").contains("\"value\":3"));
            }
        }
        assertThat(warnings).isEmpty();
    }

    private static void line(java.io.OutputStream out, int value) throws IOException {
        out.write(("{\"tag\":\"Piped\",\"value\":" + value + "}\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    @Test
    void aProgramThatWritesManyWarningsEnds() throws Exception {
        Scripts.Result r = Scripts.run(List.of("/bin/sh", "-c", "i=0; while [ $i -lt 5000 ]; do "
                + "echo 'a warning of forty characters, or nearly' >&2; i=$((i+1)); done; echo 5"),
                Map.of("PATH", "/usr/bin:/bin"), new byte[0], Duration.ofSeconds(5), 100);
        assertThat(r.why(Duration.ofSeconds(5), 100)).contains("status 0: a warning");
        assertThat(r.text().strip()).isEqualTo("5");
    }

    @Test
    void closeKeepsTheLastAcceptedWrite() throws Exception {
        ServeConfig config = config("""
                state-dir: kept
                writes: { allow-from: [ 127.0.0.1 ] }
                tags: [ { name: A, type: DINT, writable: true } ]
                """);
        Path state = dir.resolve("kept/values.json");
        int last = 200;
        try (Serve serve = serve(config, false);
                com.monindo.protocol.ethip.client.EthipClient c =
                        com.monindo.protocol.ethip.client.EthipClient.builder().build()) {
            serve.start(new StdinLines(System.in));
            c.connect();
            var logix = c.logix(new com.monindo.protocol.ethip.client.EthipTarget(serve.address(),
                    com.monindo.protocol.ethip.Route.none()));
            for (int i = 1; i <= last; i++) {
                logix.writeTag(new com.monindo.protocol.ethip.TagName("A"),
                        com.monindo.protocol.ethip.TagValue.of(CipType.DINT, i)).toCompletableFuture()
                        .get(10, TimeUnit.SECONDS);
            }
        }
        String kept = Files.readString(state);
        assertThat(kept).contains("c8000000");
        // Nothing of the closed device writes the file later, when a new one uses it.
        Files.writeString(state, "new");
        Thread.sleep(500);
        assertThat(Files.readString(state)).isEqualTo("new");
    }
}
