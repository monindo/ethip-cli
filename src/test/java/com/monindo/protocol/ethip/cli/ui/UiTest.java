package com.monindo.protocol.ethip.cli.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.Main;
import com.monindo.protocol.ethip.cli.TestSite;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.PipedReader;
import java.io.PipedWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** {@code ethip ui}: its guards and its API, as a browser uses them. */
@Timeout(90)
class UiTest {

    @TempDir
    private Path dir;

    private TestSite site;
    private final HttpClient http = HttpClient.newHttpClient();
    private Thread server;
    private String base;
    private String token;
    private String cookie;

    @BeforeEach
    void start() {
        site = new TestSite(dir);
    }

    @AfterEach
    void stop() throws InterruptedException {
        if (server != null) {
            server.interrupt();
            server.join(30_000);
        }
        http.close();
        site.close();
    }

    private void ui(String... globals) throws Exception {
        PipedWriter out = new PipedWriter();
        BufferedReader from = new BufferedReader(new PipedReader(out, 1 << 16));
        CompletableFuture<Integer> code = new CompletableFuture<>();
        String[] args = java.util.stream.Stream.concat(java.util.Arrays.stream(globals),
                java.util.stream.Stream.of("ui", "--duration", "60s")).toArray(String[]::new);
        server = Thread.ofPlatform().start(() -> code.complete(Main.run(args, new PrintWriter(out, true),
                new PrintWriter(new StringWriter(), true), false, site.host(InputStream.nullInputStream()))));
        URI url = URI.create(from.readLine());
        base = "http://127.0.0.1:" + url.getPort();
        token = url.getQuery().substring("token=".length());
        HttpResponse<String> first = send(HttpRequest.newBuilder(URI.create(base + "/?token=" + token)));
        assertThat(first.statusCode()).isEqualTo(303);
        cookie = first.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return http.send(request.build(), BodyHandlers.ofString());
    }

    private HttpRequest.Builder page(String path) {
        return HttpRequest.newBuilder(URI.create(base + path)).header("Cookie", cookie);
    }

    private HttpResponse<String> post(String path, String body) throws IOException, InterruptedException {
        return send(page(path).header("Origin", base).header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(body)));
    }

    private Map<String, Object> api(String path, String body) throws Exception {
        HttpResponse<String> r = post(path, body);
        return JsonReader.readObject(r.body());
    }

    @Test
    void theGuardsRefuseEveryOtherRequest() throws Exception {
        ui();
        assertThat(send(HttpRequest.newBuilder(URI.create(base + "/"))).statusCode()).isEqualTo(401);
        assertThat(send(HttpRequest.newBuilder(URI.create(base + "/?token=00"))).statusCode()).isEqualTo(401);
        HttpResponse<String> index = send(page("/"));
        assertThat(index.statusCode()).isEqualTo(200);
        assertThat(index.headers().firstValue("Content-Security-Policy").orElseThrow()).contains("default-src 'none'");
        for (String file : List.of("/app.js", "/app.css", "/api/info")) {
            assertThat(send(page(file)).statusCode()).isEqualTo(200);
        }
        assertThat(send(page("/other")).statusCode()).isEqualTo(404);
        assertThat(send(page("/api/call").DELETE()).statusCode()).isEqualTo(405);
        assertThat(send(page("/api/call").header("Origin", "http://example.com")
                .header("Content-Type", "application/json").POST(BodyPublishers.ofString("{}"))).statusCode())
                .isEqualTo(403);
        assertThat(send(page("/api/call").header("Origin", base).header("Content-Type", "text/plain")
                .POST(BodyPublishers.ofString("{}"))).statusCode()).isEqualTo(415);
        assertThat(post("/api/call", "nonsense").statusCode()).isEqualTo(400);
        assertThat(post("/api/call", "x".repeat(70_000)).statusCode()).isEqualTo(413);
        assertThat(post("/api/nothing", "{}").statusCode()).isEqualTo(404);
        assertThat(post("/api/call", "{\"tool\":\"write\"}").statusCode()).isEqualTo(400);
        assertThat(post("/api/call", "{\"tool\":\"read\",\"arguments\":{}}").statusCode()).isEqualTo(400);
        // A request for another host name, as a DNS rebinding sends it.
        try (Socket s = new Socket("127.0.0.1", URI.create(base).getPort())) {
            s.getOutputStream().write("GET / HTTP/1.1\r\nHost: attacker.example\r\nConnection: close\r\n\r\n"
                    .getBytes(StandardCharsets.US_ASCII));
            assertThat(new String(s.getInputStream().readAllBytes(), StandardCharsets.US_ASCII)).contains(" 421 ");
        }
    }

    @Test
    void theApiReadsAndAWriteNeedsItsPlan() throws Exception {
        ui();
        String device = site.device();
        assertThat(post("/api/call", "{\"tool\":\"list_tags\",\"arguments\":{\"device\":\"" + device + "\"}}")
                .body()).contains("Counter");
        String write = "{\"tool\":\"write\",\"arguments\":{\"device\":\"" + device
                + "\",\"name\":\"Counter\",\"values\":[\"%s\"]}}";
        Map<String, Object> plan = api("/api/plan", write.formatted("21"));
        assertThat((String) plan.get("question")).contains("Counter", "21", "7");
        assertThat(site.integer("Counter")).isEqualTo(7);
        String send = "{\"plan\":\"" + plan.get("plan") + "\"}";
        assertThat(api("/api/send", send)).containsEntry("code", 0L);
        assertThat(site.integer("Counter")).isEqualTo(21);
        assertThat(post("/api/send", send).statusCode()).isEqualTo(410);

        plan = api("/api/plan", write.formatted("22"));
        assertThat(site.run("--yes", "write", device, "Counter", "30").code()).isZero();
        assertThat(api("/api/send", "{\"plan\":\"" + plan.get("plan") + "\"}").toString()).contains("not sent");
        assertThat(site.integer("Counter")).isEqualTo(30);

        plan = api("/api/plan", write.formatted("23"));
        assertThat(post("/api/cancel", "{\"plan\":\"" + plan.get("plan") + "\"}").statusCode()).isEqualTo(200);
        assertThat(post("/api/send", "{\"plan\":\"" + plan.get("plan") + "\"}").statusCode()).isEqualTo(410);
        assertThat(api("/api/plan", write.formatted("x"))).containsKey("error");
        assertThat(dir.resolve("state/audit.jsonl")).content().contains("\"via\":\"ui\"");
        assertThat(site.run("--yes", "undo").code()).isZero();
    }

    @Test
    void aReadOnlyRunPlansNothing() throws Exception {
        ui("--read-only");
        Map<String, Object> plan = api("/api/plan", "{\"tool\":\"write\",\"arguments\":{\"device\":\""
                + site.device() + "\",\"name\":\"Counter\",\"values\":[\"1\"]}}");
        assertThat(plan).doesNotContainKey("plan").containsEntry("code", 5L);
        assertThat(site.integer("Counter")).isEqualTo(7);
    }

    @Test
    void theOptionsAreChecked() {
        assertThat(site.run("ui", "--listen", "192.0.2.1:80").code()).isEqualTo(2);
        assertThat(site.run("--yes", "ui").code()).isEqualTo(2);
        assertThat(site.run("ui", "--duration", "x").code()).isEqualTo(2);
        assertThat(site.run("ui", "--listen", "127.0.0.1:1", "--duration", "1s").code()).isIn(0, 2);
    }

    @Test
    void aDefectGivesTheStatus500AndTheServerGoesOn() throws Exception {
        UiServer.Runner failing = new UiServer.Runner() {
            @Override
            public UiServer.Outcome run(List<String> args) {
                throw new IllegalStateException("secret detail");
            }

            @Override
            public UiServer.Outcome change(List<String> args, com.monindo.protocol.ethip.cli.safety.Confirmer c) {
                throw new IllegalStateException("secret detail");
            }
        };
        try (UiServer ui = UiServer.start(new java.net.InetSocketAddress("127.0.0.1", 0), failing,
                new UiServer.Info(null, null, "1"), java.time.Clock.systemUTC(), line -> { })) {
            base = "http://127.0.0.1:" + ui.address().getPort();
            cookie = send(HttpRequest.newBuilder(ui.url())).headers().firstValue("Set-Cookie").orElseThrow()
                    .split(";")[0];
            HttpResponse<String> r = post("/api/call", "{\"tool\":\"identify\",\"arguments\":{\"device\":\"127.0.0.1\"}}");
            assertThat(r.statusCode()).isEqualTo(500);
            assertThat(r.body()).doesNotContain("secret");
            assertThat(send(page("/api/info")).statusCode()).isEqualTo(200);
        }
    }
}
