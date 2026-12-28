package com.monindo.protocol.ethip.cli.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monindo.protocol.ethip.cli.Main;
import com.monindo.protocol.ethip.cli.TestSite;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.PipedReader;
import java.io.PipedWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** {@code ethip ui}: its guards and its API, as a browser uses them. */
@Timeout(90)
class UiTest {

    private static final JsonReader.Limits LIMITS = new JsonReader.Limits(16 << 20, 64, 1_000_000, 1 << 20);

    @TempDir
    private Path dir;

    private TestSite site;
    private final HttpClient http = HttpClient.newHttpClient();
    private Thread server;
    private CompletableFuture<Integer> code;
    private String base;
    private String token;
    private String key;
    private String cookie;
    private long after;
    private List<String> extra = List.of();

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
        code = new CompletableFuture<>();
        String[] args = Stream.concat(Arrays.stream(globals), Stream.concat(
                Stream.of("ui", "--duration", "60s"), extra.stream())).toArray(String[]::new);
        server = Thread.ofPlatform().start(() -> code.complete(Main.run(args, new PrintWriter(out, true),
                new PrintWriter(new StringWriter(), true), false, site.host(InputStream.nullInputStream()))));
        open(URI.create(from.readLine()));
    }

    /** Opens the address as a browser does: the part after the '#' stays in the page. */
    private void open(URI url) throws Exception {
        base = "http://127.0.0.1:" + url.getPort();
        token = url.getQuery().substring("token=".length());
        key = url.getFragment().substring("key=".length());
        HttpResponse<String> first = send(HttpRequest.newBuilder(URI.create(base + "/?token=" + token)));
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.body()).contains("/start.js").doesNotContain(key).doesNotContain("{{");
        String set = first.headers().firstValue("Set-Cookie").orElseThrow();
        assertThat(set).startsWith("ethip-ui-" + url.getPort() + "=").contains("HttpOnly", "SameSite=Strict")
                .doesNotContain(key);
        cookie = set.split(";")[0];
        after = 0;
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return http.send(request.build(), BodyHandlers.ofString());
    }

    private HttpRequest.Builder page(String path) {
        return HttpRequest.newBuilder(URI.create(base + path)).header("Cookie", cookie);
    }

    private HttpRequest.Builder keyed(String path) {
        return page(path).header("X-Ethip-Key", key);
    }

    private HttpResponse<String> post(String path, String body) throws IOException, InterruptedException {
        return send(keyed(path).header("Origin", base).header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(body)));
    }

    private Map<String, Object> json(HttpResponse<String> r) throws Exception {
        return JsonReader.readObject(r.body(), LIMITS);
    }

    private Map<String, Object> get(String path) throws Exception {
        return json(send(keyed(path)));
    }

    private static String body(Object... pairs) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((String) pairs[i], pairs[i + 1]);
        }
        return Json.write(m, false);
    }

    /** Starts a job and gives its identifier. */
    private String job(String path, String body) throws Exception {
        HttpResponse<String> r = post(path, body);
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        return (String) json(r).get("job");
    }

    /** Follows the events until one of this type comes for the job. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> wait(String job, String type) throws Exception {
        while (true) {
            Map<String, Object> batch = get("/api/events?after=" + after);
            for (Map<String, Object> e : (List<Map<String, Object>>) batch.get("events")) {
                after = (Long) e.get("n");
                if (e.get("job").equals(job) && e.get("type").equals(type)) {
                    return e;
                }
                assertThat(e.get("job").equals(job) && e.get("type").equals("end")).as("ended first: %s", e).isFalse();
            }
        }
    }

    private Map<String, Object> run(String operation, Object... arguments) throws Exception {
        return wait(job("/api/jobs", body("operation", operation, "arguments", args(arguments))), "end");
    }

    private Map<String, Object> planned(String operation, Object... arguments) throws Exception {
        return wait(job("/api/plan", body("operation", operation, "arguments", args(arguments))), "end");
    }

    private HttpResponse<String> upload(String name, String content) throws Exception {
        return send(keyed("/api/upload?name=" + URLEncoder.encode(name, StandardCharsets.UTF_8)).header("Origin", base)
                .header("Content-Type", "application/octet-stream").POST(BodyPublishers.ofString(content)));
    }

    private String file(String name, String content) throws Exception {
        return (String) json(upload(name, content)).get("id");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return (Map<String, Object>) o;
    }

    /** The files of a job: name and content. */
    private Map<String, String> files(Map<String, Object> end) throws Exception {
        Map<String, String> found = new java.util.TreeMap<>();
        for (Object o : (List<?>) end.get("files")) {
            HttpResponse<String> r = send(keyed("/api/file?id=" + map(o).get("id")));
            assertThat(r.headers().firstValue("Content-Disposition").orElseThrow()).startsWith("attachment;");
            found.put((String) map(o).get("name"), r.body());
        }
        return found;
    }

    private Map<String, Object> plan(String value) throws Exception {
        return wait(job("/api/plan", body("operation", "write", "arguments", args("device", site.device(), "name",
                "Counter", "values", List.of(value)))), "end");
    }

    private static Map<String, Object> args(Object... pairs) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((String) pairs[i], pairs[i + 1]);
        }
        return m;
    }

    @Test
    void theGuardsRefuseEveryOtherRequest() throws Exception {
        ui();
        assertThat(send(HttpRequest.newBuilder(URI.create(base + "/"))).statusCode()).isEqualTo(401);
        assertThat(send(HttpRequest.newBuilder(URI.create(base + "/?token=00"))).statusCode()).isEqualTo(401);
        assertThat(send(HttpRequest.newBuilder(URI.create(base + "/api/info")).header("X-Ethip-Key", key))
                .statusCode()).isEqualTo(401);
        for (String file : UiServer.FILES) {
            assertThat(send(page("/" + file)).statusCode()).as(file).isEqualTo(200);
        }
        assertThat(send(page("/brand.js")).body()).startsWith("export default {").contains("Monindo");
        HttpResponse<String> icon = send(page("/icon.svg"));
        assertThat(icon.body()).doesNotContain("{{");
        assertThat(icon.headers().firstValue("Content-Type")).contains("image/svg+xml");
        for (String other : List.of("/other", "/index.html", "/brand.json", "/third-party/manifest.cdx.json",
                "/../UiServer.class", "/?x=1", "/app.js?x=1")) {
            assertThat(send(page(other)).statusCode()).as(other).isEqualTo(404);
        }
        assertThat(send(page("/").DELETE()).statusCode()).isEqualTo(405);
        assertThat(send(keyed("/api/jobs").DELETE()).statusCode()).isEqualTo(405);

        // The cookie alone is not enough: another server of this computer can get it.
        assertThat(send(page("/api/info")).statusCode()).isEqualTo(403);
        assertThat(send(page("/api/info").header("X-Ethip-Key", token)).statusCode()).isEqualTo(403);
        assertThat(send(keyed("/api/info").header("Sec-Fetch-Site", "same-site")).statusCode()).isEqualTo(403);
        assertThat(send(keyed("/api/info").header("Sec-Fetch-Site", "same-origin")).statusCode()).isEqualTo(200);
        assertThat(send(keyed("/api/jobs").header("Origin", "http://example.com")
                .header("Content-Type", "application/json").POST(BodyPublishers.ofString("{}"))).statusCode())
                .isEqualTo(403);
        assertThat(send(keyed("/api/jobs").header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString("{}"))).statusCode()).isEqualTo(403);
        assertThat(send(keyed("/api/jobs").header("Origin", base).header("Content-Type", "text/plain")
                .POST(BodyPublishers.ofString("{}"))).statusCode()).isEqualTo(415);
        assertThat(post("/api/jobs", "nonsense").statusCode()).isEqualTo(400);
        assertThat(post("/api/jobs", "x".repeat(70_000)).statusCode()).isEqualTo(413);
        assertThat(post("/api/nothing", "{}").statusCode()).isEqualTo(404);
        assertThat(send(keyed("/api/nothing")).statusCode()).isEqualTo(404);
        assertThat(send(keyed("/api/events?after=x")).statusCode()).isEqualTo(400);
        // A request for another host name, as a DNS rebinding sends it.
        try (Socket s = new Socket("127.0.0.1", URI.create(base).getPort())) {
            s.getOutputStream().write("GET / HTTP/1.1\r\nHost: attacker.example\r\nConnection: close\r\n\r\n"
                    .getBytes(StandardCharsets.US_ASCII));
            assertThat(new String(s.getInputStream().readAllBytes(), StandardCharsets.US_ASCII)).contains(" 421 ")
                    .doesNotContain(token, key);
        }
    }

    @Test
    void thePolicyHasANewNonceForEachPage() throws Exception {
        ui();
        HttpResponse<String> one = send(page("/"));
        String policy = one.headers().firstValue("Content-Security-Policy").orElseThrow();
        String nonce = policy.replaceAll(".*'nonce-([^']+)'.*", "$1");
        assertThat(policy).isEqualTo("default-src 'none'; script-src 'self'; style-src 'self' 'nonce-" + nonce
                + "'; img-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; "
                + "form-action 'none'");
        assertThat(one.body()).contains("content=\"" + nonce + "\"").doesNotContain("{{", token, key);
        assertThat(send(page("/")).headers().firstValue("Content-Security-Policy")).isNotEqualTo(policy);
        assertThat(send(page("/app.js")).headers().firstValue("Content-Security-Policy").orElseThrow())
                .doesNotContain("nonce", "unsafe");
        // The page of an error loads nothing that needs a key.
        HttpResponse<String> error = send(HttpRequest.newBuilder(URI.create(base + "/")));
        assertThat(error.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/html");
        assertThat(error.body()).contains("Open the address that ethip ui printed").doesNotContain("{{");
    }

    @Test
    void theOperationsReadTheDevice() throws Exception {
        ui();
        String device = site.device();
        assertThat(run("identify", "device", device)).containsEntry("code", 0L).asString().contains("Test PLC");
        assertThat(run("tags", "device", device).toString()).contains("Program:Main.Level");
        assertThat(run("health", "device", device).toString()).contains("findings");
        Map<String, Object> read = run("read", "device", device, "names", List.of("Counter", "Nothing"));
        assertThat(read).containsEntry("code", 6L);
        assertThat(read.get("result").toString()).contains("value=7", "Nothing");
        assertThat(run("version").toString()).contains("ethip-client");
        assertThat(run("sites")).containsEntry("code", 0L);
        Map<String, Object> failed = run("identify", "device", "nobody.invalid");
        assertThat(failed.get("result")).isNull();
        assertThat((String) failed.get("error")).isNotEmpty();
        assertThat(get("/api/jobs").toString()).contains("ethip identify " + device);
    }

    @Test
    void anUnknownOperationOrArgumentStartsNothing() throws Exception {
        ui();
        for (String body : List.of("{}", "{\"operation\":\"write\"}", "{\"operation\":\"reset\"}",
                "{\"operation\":\"read\",\"arguments\":{}}", "{\"operation\":\"read\",\"arguments\":[]}",
                body("operation", "identify", "arguments", args("device", "a", "yes", "true")),
                body("operation", "identify", "arguments", args("device", "a\nb")),
                body("operation", "identify", "arguments", args("device", "a", "slot", 999)),
                body("operation", "discover", "arguments", args("wait", "9h")),
                body("operation", "read", "arguments", args("device", "a", "names", List.of())))) {
            assertThat(post("/api/jobs", body).statusCode()).as(body).isEqualTo(400);
        }
        assertThat(post("/api/plan", "{\"operation\":\"read\"}").statusCode()).isEqualTo(400);
        assertThat(get("/api/jobs").get("jobs")).isEqualTo(List.of());
    }

    @Test
    void aWriteNeedsItsPlan() throws Exception {
        ui();
        Map<String, Object> plan = plan("21");
        assertThat(plan.get("changes")).asString().contains("target=Counter", "before=7", "value=21");
        assertThat(site.integer("Counter")).isEqualTo(7);
        String send = body("plan", plan.get("plan"));
        assertThat(wait(job("/api/send", send), "end")).containsEntry("code", 0L);
        assertThat(site.integer("Counter")).isEqualTo(21);
        assertThat(post("/api/send", send).statusCode()).isEqualTo(410);
        assertThat(post("/api/send", "{}").statusCode()).isEqualTo(410);

        // The value changed after the person read the plan.
        plan = plan("22");
        assertThat(site.run("--yes", "write", site.device(), "Counter", "30").code()).isZero();
        assertThat((String) wait(job("/api/send", body("plan", plan.get("plan"))), "end").get("error"))
                .startsWith("Not sent");
        assertThat(site.integer("Counter")).isEqualTo(30);

        plan = plan("23");
        assertThat(post("/api/forget", body("plan", plan.get("plan"))).statusCode()).isEqualTo(200);
        assertThat(post("/api/send", body("plan", plan.get("plan"))).statusCode()).isEqualTo(410);
        assertThat(plan("x").get("plan")).isNull();
        assertThat(site.integer("Counter")).isEqualTo(30);
        assertThat(dir.resolve("state/audit.jsonl")).content().contains("\"via\":\"ui\"");
        assertThat(site.run("--yes", "undo").code()).isZero();
    }

    @Test
    void aResetNeedsTheNameOfTheDevice() throws Exception {
        ui();
        Map<String, Object> plan = planned("reset", "device", site.device(), "type", 0);
        assertThat(plan).containsEntry("name", site.device());
        for (Object name : new Object[] {null, "", "127.0.0.1", true}) {
            assertThat((String) json(post("/api/send", body("plan", plan.get("plan"), "name", name))).get("error"))
                    .contains("type the name");
        }
        assertThat(site.resets).hasValue(0);
        String send = body("plan", plan.get("plan"), "name", site.device());
        assertThat(wait(job("/api/send", send), "end")).containsEntry("code", 0L);
        assertThat(site.resets).hasValue(1);
        assertThat(plan("5").get("name")).isNull();
    }

    @Test
    void theCommandDecidesWhetherAServiceIsAChange() throws Exception {
        ui();
        Map<String, Object> read = planned("service", "device", site.device(), "service", "0x0E", "path",
                "identity/1/7");
        assertThat(read).doesNotContainKey("plan").containsEntry("code", 0L);
        assertThat(read.get("result")).asString().contains("hex=");
        Map<String, Object> reset = planned("service", "device", site.device(), "service", "5", "path",
                "identity/1");
        assertThat(reset).containsEntry("name", site.device()).containsKey("plan");
        assertThat(site.resets).hasValue(0);
    }

    @Test
    void theChangesOfObjectsAndTheirUndo() throws Exception {
        ui();
        String d = site.device();
        Map<String, Object> set = planned("assembly-set", "device", d, "instance", 100, "data", "01020304");
        assertThat(wait(job("/api/send", body("plan", set.get("plan"))), "end")).containsEntry("code", 0L);
        assertThat(run("assembly-get", "device", d, "instance", 100).toString()).contains("hex=01020304");
        assertThat(planned("attr-set", "device", d, "path", "identity/1/7", "hex", "00").get("changes")).asString()
                .contains("set-attribute");
        assertThat(run("audit-log", "last", 5).toString()).contains("set-assembly", "via=ui");
        Map<String, Object> undo = planned("undo");
        assertThat(undo.get("changes")).asString().contains("before=01020304", "value=00000000");
        assertThat(wait(job("/api/send", body("plan", undo.get("plan"))), "end")).containsEntry("code", 0L);
        assertThat(run("assembly-get", "device", d, "instance", 100).toString()).contains("hex=00000000");
    }

    @Test
    void theReadsOfAllViews() throws Exception {
        ui();
        String d = site.device();
        assertThat(run("ping", "device", d, "count", 2).toString()).contains("answered=2");
        assertThat(run("doctor").get("result")).asString().contains("state directory");
        assertThat(run("network", "device", d).toString()).contains("schema");
        assertThat(run("programs", "device", d).toString()).contains("Main");
        assertThat(run("template", "device", d, "name", "Text").toString()).contains("LEN");
        assertThat(run("objects", "device", d)).containsKey("code");
        assertThat(run("attr-get", "device", d, "path", "identity/1/7").toString()).contains("hex=");
        assertThat(run("attr-list", "device", d, "path", "identity/1").toString()).contains("hex=");
        assertThat(run("read", "device", d, "names", List.of("Arr"), "count", 4).toString())
                .contains("value=[0, 0, 0, 0]");
        assertThat((String) run("pccc-read", "device", d, "names", List.of("N7:0")).get("error"))
                .contains("originator");
        assertThat(run("completion", "shell", "bash").get("result")).asString().contains("ethip");
        assertThat(run("reference", "page", "limits").get("result")).asString().startsWith("#");
        assertThat(run("describe").toString()).contains("probe-write");
        assertThat(run("skills").toString()).contains("ethip-cli");
        assertThat(run("skill-show", "name", "ethip-cli").get("result")).asString().contains("ethip");
        assertThat(run("skills-install", "agent", "claude", "scope", "user", "dry", true).toString())
                .contains("dryRun=true");
        assertThat(dir.resolve(".claude")).doesNotExist();
        assertThat(run("chassis", "device", d, "slots", 1).get("code")).isIn(0L, 3L);
        Map<String, Object> survey = run("survey", "devices", List.of(d), "snapshots", "snapshots");
        assertThat(files(survey)).containsKey("device-1.json");
    }

    @Test
    void aSnapshotOfTheSessionIsComparedAndLeavesWithTheRun() throws Exception {
        ui();
        String d = site.device();
        Map<String, Object> end = run("snapshot", "device", d);
        assertThat(files(end).get("snapshot.json")).contains("Counter");
        Object snapshot = map(((List<?>) end.get("files")).get(0)).get("id");
        assertThat(site.run("--yes", "write", d, "Counter", "8").code()).isZero();
        assertThat(run("diff-live", "first", snapshot, "device", d).get("result")).asString()
                .contains("before=7", "after=8");
        String other = file("snapshot.json", files(end).get("snapshot.json").replace("Test PLC", "Other"));
        assertThat(run("diff", "first", snapshot, "second", other).get("result")).asString().contains("Other");

        Map<String, Object> list = run("tags-export", "device", d, "file", "tags.csv");
        Object csv = map(((List<?>) list.get("files")).get(0)).get("id");
        assertThat(run("tags-check", "first", csv)).containsEntry("code", 0L);
        assertThat(run("tags-diff", "first", csv, "second", csv).toString()).contains("changes=[]");
        assertThat(run("tags-diff-live", "first", csv, "device", d).toString()).contains("changes=[]");
        String archive = (String) end.get("job");
        assertThat(send(keyed("/api/archive?job=" + archive)).body()).startsWith("PK");
        assertThat(send(keyed("/api/file?id=f999")).statusCode()).isEqualTo(404);
        assertThat(run("tags-check", "first", file("bad list.csv", "nonsense")).toString()).contains("problems=[line");
        assertThat((String) run("diff", "first", csv, "second", csv).get("error")).contains("tags.csv")
                .doesNotContain("in1/", "ui-files");

        server.interrupt();
        server.join(30_000);
        try (Stream<Path> s = Files.list(dir.resolve("state"))) {
            assertThat(s.map(p -> p.getFileName().toString())).noneMatch(n -> n.startsWith("ui-"));
        }
    }

    @Test
    void anUploadHasLimits() throws Exception {
        ui();
        for (String name : List.of("", "../x", ".hidden", "a/b", "a\\b", "x".repeat(101), "a\"b")) {
            assertThat(upload(name, "x").statusCode()).as(name).isEqualTo(400);
        }
        assertThat(upload("big.csv", "x".repeat((4 << 20) + 1)).statusCode()).isEqualTo(413);
        assertThat(send(page("/api/upload?name=a").header("Origin", base)
                .header("Content-Type", "application/octet-stream").POST(BodyPublishers.ofString("x"))).statusCode())
                .isEqualTo(403);
        assertThat(send(keyed("/api/upload?name=a").header("Origin", "http://example.com")
                .header("Content-Type", "application/octet-stream").POST(BodyPublishers.ofString("x"))).statusCode())
                .isEqualTo(403);
        String first = file("a.csv", "name,type,count\n");
        for (int i = 0; i < SessionFiles.MAX_UPLOADS; i++) {
            file("b.csv", "x");
        }
        for (Object id : new Object[] {first, "/etc/passwd", 7, List.of()}) {
            assertThat(post("/api/jobs", body("operation", "tags-check", "arguments", args("first", id)))
                    .statusCode()).as("%s", id).isEqualTo(400);
        }
    }

    @Test
    void aCheckoutAsksOnceInsideTheJobWithTheValuesBefore() throws Exception {
        ui();
        String plan = file("plan.yaml", """
                steps:
                  - { name: read, device: "%1$s", read: Counter, equals: "7" }
                  - { name: write, device: "%1$s", write: Counter, value: "9", expect: { tag: Counter, equals: "9" } }
                """.formatted(site.device()));
        String job = job("/api/jobs", body("operation", "checkout", "arguments", args("first", plan)));
        Map<String, Object> question = map(wait(job, "ask").get("question"));
        assertThat(question.get("changes").toString()).contains("before=7, value=9", "before=9, value=7");
        assertThat(question.get("name")).isNull();
        // A page that loads again finds the question.
        assertThat(get("/api/jobs").toString()).contains((String) question.get("id"));
        assertThat(json(post("/api/answer", body("job", job, "question", "q0", "yes", true))).get("error"))
                .isNotNull();
        assertThat(json(post("/api/answer", body("job", job, "question", question.get("id"), "yes", true))))
                .containsEntry("taken", true);
        Map<String, Object> end = wait(job, "end");
        assertThat(end).containsEntry("code", 0L);
        assertThat(files(end)).containsOnlyKeys("junit.xml", "report.md");
        assertThat(files(end).get("report.md")).contains("2 passed").doesNotContain("in1/");
        assertThat(site.integer("Counter")).isEqualTo(7);
        assertThat(get("/api/events?job=" + job).toString()).contains("step=write, outcome=pass, done=2, total=2");

        for (boolean stop : new boolean[] {true, false}) {
            job = job("/api/jobs", body("operation", "checkout", "arguments", args("first", plan)));
            question = map(wait(job, "ask").get("question"));
            post(stop ? "/api/stop" : "/api/answer", stop ? body("job", job)
                    : body("job", job, "question", question.get("id"), "yes", false));
            assertThat(wait(job, "end")).containsEntry("code", 5L);
        }
        assertThat(site.integer("Counter")).isEqualTo(7);
    }

    @Test
    void aWriteCheckNeedsTheNameAndGivesItsReport() throws Exception {
        ui();
        String d = site.device();
        assertThat(run("probe-write", "device", d).get("result")).asString().contains("candidates");
        String job = job("/api/jobs", body("operation", "probe-write", "verbose", true, "arguments", args("device", d,
                "tags", List.of("Counter"))));
        Map<String, Object> question = map(wait(job, "ask").get("question"));
        assertThat(question).containsEntry("name", d);
        String id = (String) question.get("id");
        assertThat((String) json(post("/api/answer", body("job", job, "question", id, "yes", true, "name", "x")))
                .get("error")).contains("type the name");
        post("/api/answer", body("job", job, "question", id, "yes", true, "name", d));
        Map<String, Object> end = wait(job, "end");
        assertThat(end).containsEntry("code", 0L);
        assertThat(files(end).values().iterator().next()).contains("ethip-probe-write/1", "\"notRestored\": []");
        assertThat(get("/api/events?job=" + job).toString()).contains("text=> ", "text=report written: probe-write-")
                .doesNotContain("text=report written: /");
        assertThat(site.integer("Counter")).isEqualTo(7);
    }

    @Test
    void theProfilesOfThePageKeepTheirLock() throws Exception {
        ui();
        assertThat(run("site-add", "name", "open", "broadcast", "192.0.2.255", "devices",
                List.of("plc=" + site.device()))).containsEntry("code", 0L);
        assertThat(run("site-show", "name", "open").toString()).contains("readOnly=false", "plc=", "writable=[]");
        assertThat(run("site-add", "name", "locked", "readOnly", true)).containsEntry("code", 0L);
        for (String operation : List.of("site-add", "site-remove")) {
            assertThat((String) json(post("/api/jobs", body("operation", operation, "arguments",
                    args("name", "locked")))).get("error")).contains("read-only");
        }
        assertThat(run("site-add", "name", "../x")).containsEntry("code", 2L);
        assertThat(run("site-use", "name", "locked")).containsEntry("code", 0L);
        assertThat(get("/api/info")).containsEntry("site", "locked").extracting("readOnly").isNotNull();
        assertThat(run("site-use", "name", "open")).containsEntry("code", 0L);
        assertThat(run("site-remove", "name", "open")).containsEntry("code", 0L);
        Files.writeString(dir.resolve("config/sites/bad.yaml"), "nonsense: [");
        assertThat((String) json(post("/api/jobs", body("operation", "site-remove", "arguments",
                args("name", "bad")))).get("error")).contains("read-only");
    }

    @Test
    void thePageRunsOnlyTheConfigurationsOfItsStart() throws Exception {
        Files.writeString(dir.resolve("plant.yaml"), """
                device: { vendor-id: 1234, serial: 1, name: Page device }
                network: { bind: 127.0.0.1, port: 0 }
                tags:
                  - { name: Level, type: DINT, source: { value: 5 } }
                """);
        assertThat(site.run("ui", "--serve-config", "missing.yaml", "--duration", "1s").code()).isEqualTo(2);
        extra = List.of("--serve-config", "plant.yaml");
        ui();
        assertThat(get("/api/info").get("configurations")).isEqualTo(List.of("plant.yaml"));
        assertThat(run("serve-check", "file", 0).toString()).contains("tags=1");
        for (Object other : new Object[] {1, -1, "plant.yaml", file("own.yaml", "x")}) {
            assertThat(post("/api/jobs", body("operation", "serve", "arguments", args("file", other))).statusCode())
                    .isEqualTo(400);
        }
        String job = job("/api/jobs", body("operation", "serve", "arguments", args("file", 0)));
        String line = String.valueOf(wait(job, "data").get("data"));
        String address = line.replaceFirst("listening on (\\S+) .*", "$1");
        assertThat(run("read", "device", address, "names", List.of("Level")).toString()).contains("value=5");
        post("/api/stop", body("job", job));
        assertThat(wait(job, "end")).containsEntry("code", 0L);
    }

    @Test
    void aSimulatedDeviceRunsUntilItIsStopped() throws Exception {
        ui("--originator", "1234:1");
        String tags = file("tags.csv", "name,type,count\nA,DINT,1\n");
        int free;
        try (ServerSocket s = new ServerSocket(0)) {
            free = s.getLocalPort();
        }
        String job = job("/api/jobs", body("operation", "sim", "arguments", args("tags", tags, "bind", "127.0.0.1:"
                + free, "name", "Page sim")));
        assertThat(wait(job, "data").get("data")).asString().contains("with 1 tags", "every write is refused");
        post("/api/stop", body("job", job));
        assertThat(wait(job, "end")).containsEntry("code", 0L);
        // A connection needs a confirmation, with the name when it can disturb.
        for (boolean only : new boolean[] {false, true}) {
            job = job("/api/jobs", body("operation", "io-listen", "arguments", args("device", site.device(), "input",
                    "100:4", "heartbeat", 152, "listenOnly", only)));
            Map<String, Object> question = map(wait(job, "ask").get("question"));
            assertThat(question.get("name")).isEqualTo(only ? site.device() : null);
            post("/api/answer", body("job", job, "question", question.get("id"), "yes", false));
            assertThat(wait(job, "end")).containsEntry("code", 5L);
        }
    }

    @Test
    void aReadOnlyRunPlansNothingAlsoWithOtherSettings() throws Exception {
        ui("--read-only");
        assertThat(get("/api/info").get("readOnly")).asString().isNotEmpty();
        assertThat(plan("1")).doesNotContainKey("plan").containsEntry("code", 5L);
        assertThat(json(post("/api/settings", "{\"timeout\":\"2s\"}")).get("readOnly")).asString().isNotEmpty();
        assertThat(plan("1")).doesNotContainKey("plan").containsEntry("code", 5L);
        assertThat(site.integer("Counter")).isEqualTo(7);
    }

    @Test
    void theSettingsChangeOnlyWhenNoJobRuns() throws Exception {
        ui();
        Object plan = plan("9").get("plan");
        Map<String, Object> next = json(post("/api/settings", "{\"broadcast\":\"192.0.2.255\",\"timeout\":\"2s\"}"));
        assertThat(next).containsEntry("broadcast", "192.0.2.255");
        assertThat(post("/api/send", body("plan", plan)).statusCode()).as("a plan of the earlier settings")
                .isEqualTo(410);
        for (String wrong : List.of("{\"timeout\":\"9h\"}", "{\"site\":\"nothing\"}", "{\"originator\":\"x\"}")) {
            assertThat(json(post("/api/settings", wrong)).get("error")).as(wrong).isNotNull();
        }
        assertThat(post("/api/settings", "{\"readOnly\":false}").statusCode()).isEqualTo(400);
        assertThat(post("/api/settings", "{\"timeout\":5}").statusCode()).isEqualTo(400);
        assertThat(get("/api/info")).containsEntry("broadcast", "192.0.2.255");
        String job = job("/api/jobs", body("operation", "watch", "arguments", args("device", site.device(), "names",
                List.of("Counter"))));
        assertThat((String) json(post("/api/settings", "{}")).get("error")).contains("a job runs");
        post("/api/stop", body("job", job));
        wait(job, "end");
    }

    @Test
    void aWatchGivesValuesUntilItIsStoppedAndASecondPageSeesThem() throws Exception {
        ui();
        String job = job("/api/jobs", body("operation", "watch", "arguments", args("device", site.device(), "poll",
                "100ms", "names", List.of("Counter"))));
        assertThat(wait(job, "data").get("data")).asString().contains("Counter", "value=7");
        assertThat(site.run("--yes", "write", site.device(), "Counter", "8").code()).isZero();
        assertThat(wait(job, "data").get("data")).asString().contains("value=8");
        // A page that loads again gets every event of the job.
        assertThat(get("/api/events?job=" + job).toString()).contains("value=7", "value=8");
        assertThat(json(post("/api/stop", body("job", job)))).containsEntry("stopping", true);
        assertThat(wait(job, "end")).containsEntry("code", 0L);
        assertThat(json(post("/api/stop", body("job", job)))).containsEntry("stopping", false);
        assertThat(json(post("/api/stop", "{\"job\":7}"))).containsEntry("stopping", false);
    }

    @Test
    void theEndOfTheServerStopsItsJobs() throws Exception {
        ui();
        job("/api/jobs", body("operation", "watch", "arguments", args("device", site.device(), "names",
                List.of("Counter"))));
        server.interrupt();
        server.join(30_000);
        assertThat(code.get()).isZero();
    }

    @Test
    void theOptionsAreChecked() {
        assertThat(site.run("ui", "--listen", "192.0.2.1:80").code()).isEqualTo(2);
        assertThat(site.run("--yes", "ui").code()).isEqualTo(2);
        assertThat(site.run("ui", "--duration", "x").code()).isEqualTo(2);
        assertThat(site.run("--broadcast", "x y", "ui", "--duration", "1s").code()).isEqualTo(2);
        assertThat(site.run("ui", "--listen", "127.0.0.1:1", "--duration", "1s").code()).isIn(0, 2);
    }

    @Test
    void theBrowserGetsAPrivateFileAndNotTheAddress() throws Exception {
        Path state = dir.resolve("state");
        URI url = URI.create("http://127.0.0.1:1/?token=aa#key=bb");
        ProcessBuilder[] started = new ProcessBuilder[1];
        try (Browser b = Browser.open(site.host(InputStream.nullInputStream()), state, url, p -> started[0] = p)) {
            assertThat(started[0].command()).containsExactly("xdg-open", "open.html");
            Path file = started[0].directory().toPath().resolve("open.html");
            assertThat(file).content().contains(url.toString());
            assertThat(Files.getPosixFilePermissions(file)).hasSize(2);
            assertThat(Files.getPosixFilePermissions(file.getParent())).hasSize(3);
        }
        assertThat(started[0].directory()).doesNotExist();
        assertThatThrownBy(() -> Browser.open(site.host(InputStream.nullInputStream()), state, url, p -> {
            started[0] = p;
            throw new IOException("no program");
        })).isInstanceOf(IOException.class);
        assertThat(started[0].directory()).doesNotExist();
    }

    @Test
    void aDefectGivesNoDetailAndTheServerGoesOn() throws Exception {
        UiServer.Runner failing = new UiServer.Runner() {
            @Override
            public int run(UiServer.Run run, Writer out, Writer err) {
                throw new IllegalStateException("secret detail");
            }

            @Override
            public boolean locked(String name) {
                return false;
            }

            @Override
            public UiServer.Info check(Settings settings) {
                if (settings.site() != null) {
                    throw new IllegalStateException("secret detail");
                }
                return new UiServer.Info(null, null, false, null, "1");
            }
        };
        int[] opened = new int[1];
        UiServer.Session session = new UiServer.Session(Clock.systemUTC(), line -> { }, () -> opened[0]++, dir,
                List.of());
        assertThatThrownBy(() -> UiServer.start(new InetSocketAddress("192.0.2.1", 0), failing,
                new Settings(null, null, null, null, false), session))
                .isInstanceOf(IllegalArgumentException.class);
        try (UiServer ui = UiServer.start(new InetSocketAddress("127.0.0.1", 0), failing,
                new Settings(null, null, null, null, false), session)) {
            open(ui.url());
            assertThat(opened[0]).isEqualTo(1);
            assertThat(run("version")).containsEntry("error", "internal error").containsEntry("code", 1L);
            HttpResponse<String> r = post("/api/settings", "{\"site\":\"x\"}");
            assertThat(r.statusCode()).isEqualTo(500);
            assertThat(r.body()).doesNotContain("secret");
            assertThat(send(keyed("/api/info")).statusCode()).isEqualTo(200);
        }
    }
}
