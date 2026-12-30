package com.monindo.protocol.ethip.cli.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.Main;
import com.monindo.protocol.ethip.cli.TestSite;
import com.monindo.protocol.ethip.cli.json.Json;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PipedReader;
import java.io.PipedWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** {@code ethip mcp} with a scripted client. */
@Timeout(60)
class McpTest {

    @TempDir
    private Path dir;

    private TestSite site;

    @BeforeEach
    void start() {
        site = new TestSite(dir);
    }

    @AfterEach
    void stop() {
        site.close();
    }

    /** A client of one server run. */
    private final class Client implements AutoCloseable {

        private final PipedOutputStream to = new PipedOutputStream();
        private final BufferedReader from;
        private final StringWriter errors = new StringWriter();
        private final CompletableFuture<Integer> code;
        private int id;

        Client(String... args) throws IOException {
            PipedInputStream in = new PipedInputStream(to, 1 << 16);
            PipedWriter out = new PipedWriter();
            from = new BufferedReader(new PipedReader(out, 1 << 20));
            code = CompletableFuture.supplyAsync(() -> {
                int c = Main.run(args, new PrintWriter(out, true), new PrintWriter(errors, true), false,
                        site.host(in));
                try {
                    out.close();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
                return c;
            });
        }

        void send(Map<String, Object> message) throws IOException {
            to.write((Json.write(message, false) + "\n").getBytes(StandardCharsets.UTF_8));
            to.flush();
        }

        String request(String method, Map<String, Object> params) throws IOException {
            send(Map.of("jsonrpc", "2.0", "id", ++id, "method", method, "params", params));
            return from.readLine();
        }

        String initialize() throws IOException {
            String answer = request("initialize", Map.of("protocolVersion", "2025-11-25", "capabilities", Map.of(),
                    "clientInfo", Map.of("name", "test", "version", "1")));
            send(Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));
            return answer;
        }

        String call(String tool, Map<String, Object> arguments) throws IOException {
            return request("tools/call", Map.of("name", tool, "arguments", arguments));
        }

        @Override
        public void close() throws Exception {
            to.close();
            assertThat(code.get(30, TimeUnit.SECONDS)).isZero();
        }
    }

    @Test
    void theReadToolsReadAndThereIsNoWrite() throws Exception {
        String device = site.device();
        try (Client mcp = new Client("mcp")) {
            assertThat(mcp.initialize()).contains("\"instructions\"", "Read-only");
            assertThat(mcp.request("tools/list", Map.of())).contains("\"read\"", "\"audit_health\"")
                    .doesNotContain("\"write\"");
            assertThat(mcp.call("identify", Map.of("device", device))).contains("Test PLC");
            assertThat(mcp.call("read", Map.of("device", device, "names", List.of("Counter")))).contains("Counter");
            assertThat(mcp.call("list_tags", Map.of("device", device))).contains("Speed");
            assertThat(mcp.call("get_attribute", Map.of("device", device, "path", "identity/1/1")))
                    .contains("\"isError\":false");
            assertThat(mcp.call("watch", Map.of("device", device, "names", List.of("Counter"), "duration", "5s",
                    "count", 2L, "poll", "100ms"))).contains("ethip-cli/mcp-watch/1");
            assertThat(mcp.call("survey", Map.of("devices", List.of(device)))).contains("productName");
            assertThat(mcp.call("snapshot", Map.of("device", device))).contains("ethip-cli/snapshot/1");
            assertThat(mcp.call("audit_health", Map.of("device", device))).contains("findings");
            assertThat(mcp.call("discover", Map.of())).contains("\"isError\":true", "broadcast");
            assertThat(mcp.call("write", Map.of("device", device, "name", "Counter", "values", List.of("1"))))
                    .contains("error");
            assertThat(mcp.call("read", Map.of("device", device, "colour", "red"))).contains("colour");
        }
        assertThat(site.integer("Counter")).isEqualTo(7);
    }

    private void profile(String writable) throws IOException {
        Path sites = Files.createDirectories(dir.resolve("config/sites"));
        Files.writeString(sites.resolve("lab.yaml"), "devices: { plc: \"" + site.device() + "\" }\n" + writable);
    }

    @Test
    void theWriteToolChangesOnlyTheTagsOfTheProfile() throws Exception {
        profile("mcp: { writable: [ \"plc Counter\" ] }\n");
        try (Client mcp = new Client("--site", "lab", "mcp", "--allow-write")) {
            mcp.initialize();
            assertThat(mcp.request("tools/list", Map.of())).contains("\"write\"", "plc Counter");
            assertThat(mcp.call("write", Map.of("device", "plc", "name", "Counter", "values", List.of("11"))))
                    .contains("\"isError\":false");
            assertThat(mcp.call("write", Map.of("device", "plc", "name", "Speed", "values", List.of("1"))))
                    .contains("\"isError\":true", "mcp.writable");
            // The address of a listed alias is the same device.
            assertThat(mcp.call("write", Map.of("device", site.device(), "name", "Counter", "values",
                    List.of("11")))).contains("\"isError\":false");
        }
        assertThat(site.integer("Counter")).isEqualTo(11);
        assertThat(dir.resolve("state/audit.jsonl")).content().contains("\"via\":\"mcp\"");
    }

    @Test
    void aServerThatRunsKeepsTheSiteOfItsStart() throws Exception {
        profile("mcp: { writable: [ \"plc Counter\" ] }\n");
        // Another site gives the name plc to no device, and lets an agent write another tag.
        Files.writeString(dir.resolve("config/sites/other.yaml"), "devices: { line: \"" + site.device()
                + "\" }\nmcp: { writable: [ \"line Speed\", \"" + site.device() + " Speed\" ] }\n");
        assertThat(site.run("site", "use", "lab").code()).isZero();
        try (Client mcp = new Client("mcp", "--allow-write")) {
            mcp.initialize();
            // As from another terminal, while the server runs.
            assertThat(site.run("site", "use", "other").code()).isZero();
            assertThat(mcp.call("read", Map.of("device", "plc", "names", List.of("Counter"))))
                    .contains("\"isError\":false");
            assertThat(mcp.call("write", Map.of("device", "plc", "name", "Counter", "values", List.of("11"))))
                    .contains("\"isError\":false");
            assertThat(mcp.call("write", Map.of("device", site.device(), "name", "Speed", "values", List.of("1"))))
                    .contains("\"isError\":true", "mcp.writable");
        }
        assertThat(site.integer("Counter")).isEqualTo(11);
        assertThat(dir.resolve("state/audit.jsonl")).content().contains("\"site\":\"lab\"")
                .doesNotContain("\"site\":\"other\"");
        // A server without a site stays without one.
        assertThat(site.run("site", "use", "--none").code()).isZero();
        try (Client mcp = new Client("mcp")) {
            mcp.initialize();
            assertThat(site.run("site", "use", "lab").code()).isZero();
            assertThat(mcp.call("read", Map.of("device", "plc", "names", List.of("Counter"))))
                    .contains("\"isError\":true");
            assertThat(mcp.call("read", Map.of("device", site.device(), "names", List.of("Counter"))))
                    .contains("\"isError\":false");
        }
    }

    @Test
    void theOptionsThatCannotBeHonouredAreRefused() throws Exception {
        profile("");
        List<String[]> wrong = new ArrayList<>();
        wrong.add(new String[] {"mcp", "--validate-each-write"});
        wrong.add(new String[] {"mcp", "--allow-write"});
        wrong.add(new String[] {"--site", "lab", "mcp", "--allow-write"});
        wrong.add(new String[] {"--yes", "--site", "lab", "mcp", "--allow-write"});
        wrong.add(new String[] {"--read-only", "--site", "lab", "mcp", "--allow-write"});
        for (String[] args : wrong) {
            assertThat(site.run(args).code()).as(String.join(" ", args)).isEqualTo(2);
        }
        profile("mcp: { writable: [ \"plc Counter\" ] }\n");
        try (Client mcp = new Client("--site", "lab", "mcp", "--allow-write", "--validate-each-write")) {
            mcp.initialize();
            // This client cannot ask the person, so nothing is written.
            assertThat(mcp.call("write", Map.of("device", "plc", "name", "Counter", "values", List.of("12"))))
                    .contains("\"isError\":true", "elicitation");
        }
        assertThat(site.integer("Counter")).isEqualTo(7);
    }

    private static final Map<String, Object> MODERN_META = Map.of("io.modelcontextprotocol/protocolVersion",
            "2026-07-28", "io.modelcontextprotocol/clientCapabilities", Map.of("elicitation",
                    Map.of("form", Map.of())));

    private static final Map<String, Object> YES = Map.of("confirm", Map.of("action", "accept", "content",
            Map.of("confirm", true)));

    private McpTestClient asking() throws Exception {
        profile("mcp: { writable: [ \"plc Counter\" ] }\n");
        return McpTestClient.cli(site.host(InputStream.nullInputStream()), "--site", "lab", "mcp", "--allow-write",
                "--validate-each-write");
    }

    private static Map<String, Object> write(String value) {
        return Map.of("device", "plc", "name", "Counter", "values", List.of(value));
    }

    private static Map<String, Object> modern(String value, Object state, Object responses) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("_meta", MODERN_META);
        p.put("name", "write");
        p.put("arguments", write(value));
        if (state != null) {
            p.put("requestState", state);
        }
        if (responses != null) {
            p.put("inputResponses", responses);
        }
        return p;
    }

    @Test
    @SuppressWarnings("unchecked")
    void aLegacyClientAsksThePersonBeforeAWrite() throws Exception {
        try (McpTestClient c = asking()) {
            c.initialize(Map.of("elicitation", Map.of()));
            for (boolean accept : new boolean[] {true, false}) {
                c.send(Map.of("jsonrpc", "2.0", "id", 50, "method", "tools/call", "params",
                        Map.of("name", "write", "arguments", write(accept ? "42" : "43"))));
                Map<String, Object> ask = c.next();
                assertThat(ask).containsEntry("method", "elicitation/create");
                assertThat(ask.toString()).contains("Counter");
                c.send(Map.of("jsonrpc", "2.0", "id", ask.get("id"), "result", accept
                        ? Map.of("action", "accept", "content", Map.of("confirm", true))
                        : Map.of("action", "decline")));
                Map<String, Object> result = (Map<String, Object>) c.next().get("result");
                assertThat(result).containsEntry("isError", !accept);
                assertThat(site.integer("Counter")).isEqualTo(42);
            }
        }
    }

    @Test
    void aModernClientConfirmsWithARetryAndOnlyTheSamePlan() throws Exception {
        try (McpTestClient c = asking()) {
            Map<String, Object> first = c.result("tools/call", modern("42", null, null));
            assertThat(first).containsEntry("resultType", "input_required");
            Map<String, Object> done = c.result("tools/call", modern("42", first.get("requestState"), YES));
            assertThat(done).containsEntry("isError", false);
            assertThat(site.integer("Counter")).isEqualTo(42);
            assertThat(c.result("tools/call", modern("42", first.get("requestState"), YES)).toString())
                    .contains("unknown, used or expired");

            first = c.result("tools/call", modern("44", null, null));
            assertThat(c.result("tools/call", modern("45", first.get("requestState"), YES)).toString())
                    .contains("not those of the call");

            first = c.result("tools/call", modern("46", null, null));
            assertThat(site.run("--yes", "write", site.device(), "Counter", "17").code()).isZero();
            assertThat(c.result("tools/call", modern("46", first.get("requestState"), YES)).toString())
                    .contains("not the one that the person confirmed");
            assertThat(site.integer("Counter")).isEqualTo(17);

            first = c.result("tools/call", modern("47", null, null));
            assertThat(c.result("tools/call", modern("47", first.get("requestState"),
                    Map.of("confirm", Map.of("action", "decline")))).toString()).contains("did not accept");
        }
    }
}
