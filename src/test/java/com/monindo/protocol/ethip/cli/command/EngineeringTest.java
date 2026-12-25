package com.monindo.protocol.ethip.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.TestSite;
import com.monindo.protocol.ethip.server.EthipServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code snapshot}, {@code diff}, {@code audit}, {@code undo} and {@code survey} against a server on loopback. */
class EngineeringTest {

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

    private String ok(String... args) {
        CliRun r = site.run(args);
        assertThat(r.code()).as(r.err()).isZero();
        return r.out();
    }

    @Test
    void theCommandsSeeTheDeviceAndUndoTheirChanges() throws IOException {
        String device = site.device();
        String table = ok("--output", "table", "snapshot", device);
        assertThat(table).contains("NAME");
        ok("snapshot", device, "--file", "a.json");
        assertThat(ok("diff", "a.json", "a.json")).contains("\"changes\": []");
        assertThat(site.run("undo").code()).isEqualTo(2);

        String tag = firstWritable();
        ok("--yes", "write", device, tag, "5");
        ok("--yes", "write", device, tag, "6");
        assertThat(ok("diff", "a.json", device, "--live")).contains("\"value\"", tag);
        assertThat(ok("audit", "log", "--limit", "1")).contains("\"sent\": 6");
        List<String> sessions = sessions();
        assertThat(sessions).hasSize(2);
        assertThat(ok("audit", "log", "--session", sessions.get(0))).contains("\"sent\": 5").doesNotContain(
                "\"sent\": 6");
        assertThat(ok("--dry-run", "undo")).contains("\"sent\": false");
        CliRun early = site.run("--yes", "undo", "--session", sessions.get(0));
        assertThat(early.code()).isEqualTo(6);
        assertThat(early.out()).contains("holds another value now", "\"sent\": false");
        assertThat(ok("--yes", "undo")).contains("\"value\": 5");
        assertThat(site.run("--yes", "undo").code()).isEqualTo(6);
        ok("--yes", "undo", "--session", sessions.get(0));
        assertThat(ok("diff", "a.json", device, "--live")).contains("\"changes\": []");
        assertThat(site.run("--yes", "undo", "--session", "none").code()).isEqualTo(2);
        assertThat(site.run("audit", "log", "--limit", "0").code()).isEqualTo(2);

        ok("--yes", "write", device, tag, "7");
        assertThat(site.run("--read-only", "--yes", "undo").code()).isEqualTo(5);

        String health = ok("audit", "health", device);
        assertThat(health).contains("\"findings\"");
        assertThat(ok("survey", device, "--snapshots", "snaps")).contains("productName");
        assertThat(dir).isDirectoryRecursivelyContaining("glob:**/device-1.json");
        CliRun gone = site.run("survey", device, "127.0.0.1:1");
        assertThat(gone.code()).isEqualTo(6);
        assertThat(site.run("sim", "--bind", "127.0.0.1:0").code()).isEqualTo(2);
        CliRun sim = site.run("--originator", "65534:1", "sim", "--from", "a.json", "--bind", "127.0.0.1:44990",
                "--duration", "200ms");
        assertThat(sim.code()).as(sim.err()).isZero();
        Files.writeString(dir.resolve("bad.json"), "{}");
        assertThat(site.run("diff", "bad.json", "a.json").code()).isEqualTo(2);
    }

    /** The sessions of the audit trail, oldest first. */
    private List<String> sessions() throws IOException {
        return Files.readString(dir.resolve("state/audit.jsonl")).lines()
                .map(l -> l.replaceFirst(".*\"session\" *: *\"([^\"]+)\".*", "$1")).distinct().toList();
    }

    @Test
    void undoTakesASessionBackWithOneWriteForEachTarget() throws IOException {
        String device = site.device();
        Files.writeString(dir.resolve("plan.yaml"), """
                steps:
                  - { device: "%1$s", write: Counter, value: 4, restore: false }
                  - { device: "%1$s", write: Counter, value: 5, restore: false }
                  - { device: "%1$s", write: Run, value: 1 }
                """.formatted(device));
        ok("--yes", "checkout", "plan.yaml");
        assertThat(site.integer("Counter")).isEqualTo(5);
        long before = Files.readString(dir.resolve("state/audit.jsonl")).lines().count();
        // Counter changed twice: one write. Run was restored: no write.
        assertThat(ok("--yes", "undo")).contains("\"value\": 7").doesNotContain("\"name\": \"Run\"");
        assertThat(site.integer("Counter")).isEqualTo(7);
        assertThat(Files.readString(dir.resolve("state/audit.jsonl")).lines().count()).isEqualTo(before + 1);
    }

    @Test
    void checkoutReadsWritesAndRestores() throws IOException {
        String device = site.device();
        Files.writeString(dir.resolve("plan.yaml"), """
                steps:
                  - { name: idle, device: "%1$s", read: Counter, equals: 7 }
                  - { name: range, device: "%1$s", read: Speed, min: -1, max: 1 }
                  - name: command
                    device: "%1$s"
                    write: Counter
                    value: 4
                    expect: { tag: Counter, equals: 4, within: 1s }
                  - { name: plain, device: "%1$s", write: Run, value: 1, restore: false }
                  - { name: fails, device: "%1$s", read: Counter, equals: 9 }
                  - { name: missing, device: "%1$s", read: NoSuchTag, equals: 9 }
                """.formatted(device));
        assertThat(ok("--dry-run", "checkout", "plan.yaml")).contains("\"passed\": 0");
        assertThat(site.run("checkout", "plan.yaml").code()).isEqualTo(5);
        CliRun r = site.run("--yes", "checkout", "plan.yaml", "--report", "report.md",
                "--junit", "report.xml");
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(r.out()).contains("\"passed\": 4", "\"failed\": 2");
        assertThat(dir.resolve("report.md")).content().contains("| command | pass |", "| fails | FAIL |");
        assertThat(dir.resolve("report.xml")).content().contains("tests=\"6\" failures=\"1\" errors=\"1\"",
                "name=\"fails\"", "<failure message=", "<error message=");
        assertThat(JunitReport.text("<a & \"b\">\u0001")).isEqualTo("&lt;a &amp; &quot;b&quot;&gt;?");
        assertThat(site.integer("Counter")).isEqualTo(7);
        assertThat(ok("audit", "log")).contains("checkout").doesNotContain("\"result\": \"failed\"");
        for (String wrong : List.of("steps: []", "steps: [ { read: A, equals: 1 } ]",
                "steps: [ { device: x, read: A } ]", "steps: [ { device: x, write: A } ]",
                "steps: [ { device: x, read: A, write: B, equals: 1 } ]",
                "steps: [ { device: x, read: 'a b', equals: 1 } ]",
                "steps: [ { device: x, read: A, min: x } ]",
                "steps: [ { device: x, read: A, equals: 1, within: 2m } ]")) {
            Files.writeString(dir.resolve("wrong.yaml"), wrong.replace("x,", "127.0.0.1,"));
            assertThat(site.run("checkout", "wrong.yaml").code()).as(wrong).isEqualTo(2);
        }
    }

    @Test
    void probeReportsNoNameAndNoAddress() throws IOException {
        String out = ok("probe", site.device(), "--file", "probe.json");
        assertThat(out).contains("ethip-probe/1", "identity/1", "tag-list");
        assertThat(dir.resolve("probe.json")).content().doesNotContain("Counter", "127.0.0.1", "serial");
        assertThat(site.run("probe", "127.0.0.1:1").code()).isEqualTo(3);
    }

    @Test
    void ioRefusesWhatItMust() {
        String device = site.device();
        assertThat(site.run("io", "listen", device, "--input", "100:4", "--heartbeat", "152").code()).isEqualTo(2);
        for (String[] wrong : new String[][] {{"--input", "100"}, {"--input", "100:4", "--rpi", "1h"},
                {"--input", "100:4", "--duration", "0s"}, {"--input", "0:4"}}) {
            List<String> args = new ArrayList<>(List.of("--originator", "65534:1", "io", "listen", device,
                    "--heartbeat", "152"));
            args.addAll(List.of(wrong));
            assertThat(site.run(args.toArray(String[]::new)).code()).as(args.toString()).isEqualTo(2);
        }
        String[] run = {"--originator", "65534:1", "io", "run", device, "--input", "100:4", "--outputs", "150:2"};
        assertThat(site.run(run).code()).isEqualTo(5);
        List<String> dry = new ArrayList<>(List.of("--dry-run"));
        dry.addAll(List.of(run));
        assertThat(site.run(dry.toArray(String[]::new)).err()).contains("io-idle");
        dry.addAll(List.of("--data", "01"));
        assertThat(site.run(dry.toArray(String[]::new)).code()).isEqualTo(2);
    }

    private String firstWritable() {
        return "Counter";
    }

    @Test
    void faultBitsAndLinkFlagsBecomeFindings() {
        List<String> found = new ArrayList<>();
        AuditCommand.Finder find = (severity, check, message) -> found.add(severity + " " + message);
        AuditCommand.status(find, 0xF00);
        AuditCommand.link(find, java.util.Map.of("linkFlags", 0L));
        AuditCommand.link(find, java.util.Map.of("linkFlags", 1L, "speedMbps", 10L));
        assertThat(found).hasSize(7).anyMatch(f -> f.startsWith("problem major unrecoverable"))
                .contains("problem the link is down", "warning the link is half duplex");
    }

    @Test
    void aTagListThatCannotBeReadIsNotAnEmptyDevice(@TempDir Path directory) {
        try (TestSite site = new TestSite(directory);
                EthipServer bare = EthipServer.builder().bindAddress(new InetSocketAddress("127.0.0.1", 0))
                        .identity(new DeviceIdentity(1, 14, 54, 20, 11, 0, 7, "No tags", 3)).build()) {
            bare.start();
            String other = "127.0.0.1:" + bare.address().getPort();

            assertThat(site.run("snapshot", other, "--file", "bare.json").code()).isZero();
            assertThat(site.run("survey", other).out()).containsPattern("\"tags\" *: *null")
                    .containsPattern("\"tagError\" *: *\"");
            assertThat(site.run("snapshot", site.device(), "--file", "plc.json").code()).isZero();
            CliRun diff = site.run("diff", "plc.json", "bare.json");
            assertThat(diff.out()).containsPattern("\"tagsCompared\" *: *false").doesNotContain("removed");
            assertThat(diff.err()).contains("the tags are not compared");
        }
    }
}
