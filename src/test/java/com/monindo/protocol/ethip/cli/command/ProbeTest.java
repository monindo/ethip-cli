package com.monindo.protocol.ethip.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.RootCommand;
import com.monindo.protocol.ethip.cli.TestSite;
import com.monindo.protocol.ethip.cli.json.JsonException;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import com.monindo.protocol.ethip.server.EthipServer;
import com.monindo.protocol.ethip.server.WritePolicy;
import com.monindo.protocol.ethip.server.WriteRequest;
import com.monindo.protocol.ethip.server.logix.StructureDefinition;
import com.monindo.protocol.ethip.server.logix.StructureMember;
import com.monindo.protocol.ethip.server.logix.TagStore;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code probe} and {@code probe-write} against a server on loopback that counts the writes. */
class ProbeTest {

    private static final StructureDefinition PUMP = new StructureDefinition(0x123, "Pump", 0x4321, 8,
            List.of(StructureMember.atomic("Speed", CipType.REAL, 0), StructureMember.atomic("Hours", CipType.DINT, 4)));

    @TempDir
    private Path dir;

    private final TagStore tags = new TagStore();
    private final AtomicInteger writes = new AtomicInteger();
    /** What happens to a write: accepted, unless a test changes it. */
    private final AtomicReference<java.util.function.IntPredicate> accept = new AtomicReference<>(n -> true);
    private TestSite site;
    private EthipServer server;
    private String device;

    @BeforeEach
    void start() {
        site = new TestSite(dir);
        tags.define("Counter", CipType.DINT);
        tags.define("Speed", CipType.REAL);
        tags.define("Run", CipType.BOOL);
        tags.define("Small", CipType.SINT);
        tags.define("Long", CipType.INT, 600);
        tags.define("Pump", PUMP, 1);
        tags.define("Text", StructureDefinition.STRING, 1);
        tags.define("Program:Main.Level", CipType.DINT);
        tags.set("Counter", TagValue.of(CipType.DINT, 7));
        tags.set("Small", TagValue.of(CipType.SINT, 127));
        server = EthipServer.builder().bindAddress(new InetSocketAddress("127.0.0.1", 0))
                .identity(new DeviceIdentity(1, 14, 54, 20, 11, 0, 4242, "Test PLC", 3)).tags(tags)
                .policy(WritePolicy.builder().allowAllTags().build())
                .writeHandler(r -> CompletableFuture.completedFuture(accept.get().test(writes.incrementAndGet())))
                .build();
        server.start();
        device = "127.0.0.1:" + server.address().getPort();
    }

    @AfterEach
    void stop() {
        server.close();
        site.close();
    }

    private Map<String, Object> report(String name) throws IOException {
        try {
            return JsonReader.readObject(Files.readString(dir.resolve(name)));
        } catch (JsonException e) {
            throw new AssertionError(e);
        }
    }

    private static Map<String, String> outcomes(Map<String, Object> report) {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        ((List<?>) report.get("checks")).forEach(c -> out.put(String.valueOf(((Map<?, ?>) c).get("name")),
                String.valueOf(((Map<?, ?>) c).get("outcome"))));
        return out;
    }

    private long integer(String tag) {
        return ((CipValue.Integral) tags.get(tag).elements().get(0)).value();
    }

    // ---- probe

    @Test
    void probeChecksADeviceAndWritesNothing() throws IOException {
        CliRun r = site.run("--read-only", "--originator", "65534:1", "probe", device, "--file", "p.json");
        assertThat(r.code()).as(r.out() + r.err()).isZero();
        assertThat(writes).hasValue(0);
        Map<String, Object> report = report("p.json");
        assertThat(report).containsEntry("schema", "ethip-probe/2").containsEntry("device", device);
        assertThat(outcomes(report)).containsKeys("identity", "identity-object", "attributes-identity",
                "get-attribute-list", "multiple-service", "tag-list", "program-tags", "read-tag", "read-by-instance",
                "read-group", "missing-tag", "read-array", "read-fragments", "templates", "structures",
                "subscription", "connection", "connection-close", "connection-large", "connection-key")
                .doesNotContainValue("fail").doesNotContainValue("no-answer");
        // The report holds the data of the device, and the command says so before the user sends it.
        assertThat(Files.readString(dir.resolve("p.json"))).contains("127.0.0.1", "4242", "Counter", "Test PLC");
        assertThat(r.err()).contains("It holds the address, the names and the values of the device.",
                "dev@monindo.com", "Nothing was sent.");
        assertThat(String.valueOf(report.get("notRun"))).contains("pccc", "io");
    }

    @Test
    void probeSendsReadServicesOnly() throws IOException {
        try (Relay relay = new Relay(device, s -> Relay.Reply.PASS)) {
            CliRun r = site.run("--read-only", "--originator", "65534:1", "probe", relay.address(), "--file",
                    "ro.json", "--io", "input-only:152:100:4", "--pccc", "N7:0", "--pccc", "ST9:0");
            assertThat(outcomes(report("ro.json"))).as(r.err()).containsEntry("connection-close", "pass")
                    .containsEntry("connection-large-close", "pass").containsEntry("connection-key-close", "pass");
            // Reads of attributes, tags and templates, a group of them, PCCC, and the open and close of connections.
            assertThat(relay.services).isSubsetOf(0x01, 0x03, 0x0E, 0x4C, 0x52, 0x55, 0x0A, 0x4B, 0x54, 0x5B, 0x4E)
                    .contains(0x01, 0x0E, 0x4C, 0x52, 0x55, 0x0A, 0x4B, 0x54, 0x5B, 0x4E);
        }
    }

    @Test
    void aCheckThatFailsInTheLibraryDoesNotEndTheRun() {
        RootCommand root = new RootCommand();
        try (Context context = new Context(new java.io.StringWriter(), new java.io.StringWriter(), false, root,
                site.host(java.io.InputStream.nullInputStream()));
                ProbeRun run = new ProbeRun(context, "probe", context.session().device(device,
                        java.util.OptionalInt.empty()))) {
            assertThat(run.check("x", "", f -> {
                throw new IllegalArgumentException("not a program name");
            })).isEqualTo(ProbeRun.fail("unexpected: not a program name"));
            assertThat(run.check("y", "", f -> {
                throw new java.util.concurrent.CompletionException(new IllegalArgumentException("a name"));
            }).detail()).isEqualTo("unexpected: a name");
        }
    }

    @Test
    void probeSaysWhatDidNotRun() throws IOException {
        CliRun r = site.onTerminal("probe", device, "--tag", "counter", "--pccc", "N7:0", "--io",
                "input-only:152:100:4");
        assertThat(r.code()).as(r.err()).isZero();
        assertThat(r.out()).contains("not run", "originator identity");
        try (var files = Files.list(dir)) {
            assertThat(files.map(f -> f.getFileName().toString())).anyMatch(
                    f -> f.matches("probe-\\d{8}-[0-9a-f]{8}\\.json"));
        }
        assertThat(site.run("probe", device, "--no-connections", "--file", "n.json").out()).contains(
                "--no-connections is given");
    }

    @Test
    void probeWorksWithADeviceWithoutTags() throws IOException {
        try (EthipServer bare = EthipServer.builder().bindAddress(new InetSocketAddress("127.0.0.1", 0))
                .identity(new DeviceIdentity(1, 12, 5, 1, 1, 0, 7, "No tags", 3)).build()) {
            bare.start();
            CliRun r = site.run("--originator", "65534:1", "probe", "127.0.0.1:" + bare.address().getPort(), "--file",
                    "b.json", "--pccc", "N7:0", "--pccc", "ST9:0", "--pccc", "N7:0/3");
            assertThat(outcomes(report("b.json"))).as(r.err()).containsEntry("tag-list", "not-applicable")
                    .containsEntry("pccc N7:0 slc", "not-applicable")
                    .containsEntry("pccc ST9:0 plc5-typed", "not-applicable");
            // The points do not exist: the device refuses the connection.
            assertThat(String.valueOf(report("b.json").get("notRun"))).contains("name one with --tag");
        }
    }

    @Test
    void probeRefusesWrongOptionsAndASilentDevice() {
        assertThat(site.run("probe", "127.0.0.1:1").code()).isEqualTo(3);
        for (String[] wrong : new String[][] {{"--tag", "N7:0"}, {"--pccc", "Counter"}, {"--io", "input-only:1"},
                {"--io", "other:1:2:3"}, {"--io", "input-only:1:2:x"},
                {"--no-connections", "--io", "listen-only:1:2:3"}}) {
            List<String> args = new ArrayList<>(List.of("probe", device));
            args.addAll(List.of(wrong));
            assertThat(site.run(args.toArray(String[]::new)).code()).as(args.toString()).isEqualTo(2);
        }
    }

    // ---- probe-write

    @Test
    void probeWriteWithoutANameListsTagsAndWritesNothing() {
        CliRun r = site.onTerminal("--read-only", "probe-write", device);
        assertThat(r.code()).as(r.err()).isZero();
        assertThat(r.out()).contains("Counter", "DINT", "7").doesNotContain("Pump", "Long");
        assertThat(r.err()).contains("No write was sent", "--dry-run");
        assertThat(writes).hasValue(0);
    }

    @Test
    void probeWriteChecksTheWritesAndPutsTheValuesBack() throws IOException {
        List<String> args = new ArrayList<>(List.of("--yes", "probe-write", device, "--file", "w.json"));
        for (String t : List.of("Counter", "Speed", "Run", "Small", "Long", "Pump", "Text", "Program:Main.Level")) {
            args.addAll(List.of("--tag", t));
        }
        Map<String, TagValue> before = new java.util.HashMap<>();
        for (String t : List.of("Counter", "Speed", "Run", "Small", "Long", "Pump", "Text")) {
            before.put(t, tags.get(t));
        }
        CliRun r = site.run(args.toArray(String[]::new));
        Map<String, Object> report = report("w.json");
        assertThat(outcomes(report)).as(r.out() + r.err()).containsKeys("write Counter", "write-by-instance Counter",
                "read-modify-write Counter", "wrong-type Counter", "write-fragments Long", "write-structure Pump",
                "write-structure-by-instance Pump", "write-structure Text", "write Program:Main.Level")
                .doesNotContainValue("fail");
        assertThat(r.code()).isZero();
        assertThat(report).containsEntry("schema", "ethip-probe-write/1").containsEntry("notRestored", List.of());
        assertThat(r.err()).contains("plan 1: write Counter", "value 8, value before 7", "The report was not sent.");
        before.forEach((t, v) -> assertThat(tags.get(t)).as(t).isEqualTo(v));
        // Each write and each restore: the refused wrong types never reach the handler.
        assertThat(writes.get()).isGreaterThan(20);
        assertThat(Files.readString(dir.resolve("state/audit.jsonl"))).contains("\"command\":\"probe-write\"");
    }

    @Test
    void probeWriteNeedsAConfirmationAndNoLock() {
        assertThat(site.run("probe-write", device, "--tag", "Counter").code()).isEqualTo(5);
        assertThat(site.run("--read-only", "--yes", "probe-write", device, "--tag", "Counter").code()).isEqualTo(5);
        CliRun dry = site.run("--dry-run", "probe-write", device, "--tag", "Counter", "--file", "d.json");
        assertThat(dry.code()).as(dry.err()).isZero();
        assertThat(dry.err()).contains("dry run: would write Counter");
        assertThat(dir.resolve("d.json")).doesNotExist();
        site.answer = Optional.of(false);
        assertThat(site.run("probe-write", device, "--tag", "Counter").code()).isEqualTo(5);
        assertThat(writes).hasValue(0);
    }

    @Test
    void probeWriteRefusesAnAgentAndDangerousNames() throws IOException {
        assertThat(McpCommand.command(List.of(), List.of("probe-write", device, "--tag", "Counter"),
                site.host(java.io.InputStream.nullInputStream()).forAgent(q -> Optional.of(true))).code())
                .isEqualTo(5);
        assertThat(site.run("--yes", "probe-write", device, "--attribute", "tcpip/1/5").code()).isEqualTo(5);
        assertThat(site.run("--yes", "probe-write", device, "--attribute", "0x39/1/1").code()).isEqualTo(5);
        assertThat(site.run("--yes", "probe-write", device, "--attribute", "0x5b/1/1").code()).isEqualTo(5);
        for (String[] wrong : new String[][] {{"--attribute", "identity/1"}, {"--pccc", "N7:0/1"},
                {"--pccc", "N7:0"}, {"--tag", "identity/1/1"}}) {
            assertThat(site.run("--yes", "probe-write", device, wrong[0], wrong[1]).code()).isEqualTo(2);
        }
        CliRun module = site.run("--yes", "probe-write", device, "--tag", "Local:O", "--tag", "Counter",
                "--tag", "Program:Main.Local:O",
                "--tag", "Counter", "--file", "m.json");
        assertThat(String.valueOf(report("m.json").get("notRun"))).as(module.err()).contains("a tag of a module",
                "Program:Main.Local:O", "named twice");
        assertThat(writes.get()).isPositive();
    }

    @Test
    void probeWriteLeavesATagThatMovesByItself() throws IOException {
        AtomicInteger n = new AtomicInteger();
        var timer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
        try {
            timer.scheduleAtFixedRate(() -> tags.set("Counter", TagValue.of(CipType.DINT, n.incrementAndGet())), 0,
                    100, TimeUnit.MILLISECONDS);
            CliRun r = site.run("--yes", "probe-write", device, "--tag", "Counter", "--file", "c.json");
            assertThat(r.err()).contains("no write is possible");
            assertThat(String.valueOf(report("c.json").get("notRun"))).contains("something else controls it");
            assertThat(writes).hasValue(0);
        } finally {
            timer.shutdownNow();
        }
    }

    @Test
    void probeWriteReportsWhatItCannotRestore() throws IOException {
        // The device takes the first write and refuses each one after it.
        accept.set(n -> n == 1);
        CliRun r = site.run("--yes", "probe-write", device, "--tag", "Counter", "--file", "x.json");
        assertThat(r.code()).isEqualTo(6);
        assertThat(r.err()).contains("NOT RESTORED: Counter, value before 7");
        assertThat(String.valueOf(report("x.json").get("notRestored"))).contains("Counter", "7");
        assertThat(writes).as("no other write goes to the target").hasValue(2);
        assertThat(integer("Counter")).isEqualTo(8);
        // The undo of the audit trail is the second way.
        accept.set(n -> true);
        assertThat(site.run("--yes", "undo").err()).contains("the request failed");
        assertThat(integer("Counter")).isEqualTo(7);
    }

    @Test
    void probeWriteLeavesAValueOfAnotherClient() throws IOException {
        // Another client writes 99 each time that the run writes: the run then finds a value that is not its own.
        server.close();
        server = EthipServer.builder().bindAddress(new InetSocketAddress("127.0.0.1", 0))
                .identity(new DeviceIdentity(1, 14, 54, 20, 11, 0, 4242, "Test PLC", 3)).tags(tags)
                .policy(WritePolicy.builder().allowAllTags().build())
                .onTagWrite(t -> {
                    writes.incrementAndGet();
                    tags.set("Counter", TagValue.of(CipType.DINT, 99));
                }).callbackExecutor(Runnable::run).build();
        server.start();
        CliRun r = site.run("--yes", "probe-write", "127.0.0.1:" + server.address().getPort(), "--tag", "Counter",
                "--file", "o.json");
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(r.err()).contains("NOT RESTORED: Counter", "a value that the run did not write");
        assertThat(integer("Counter")).isEqualTo(99);
        assertThat(writes).hasValue(1);
    }

    @Test
    void aPartOfAWriteInFragmentsIsOurs() {
        ProbeTarget.State before = ProbeTarget.State.of(CipData.of(new byte[] {1, 1, 1}));
        ProbeTarget.State test = ProbeTarget.State.of(CipData.of(new byte[] {2, 2, 2}));
        assertThat(ProbeTarget.State.of(CipData.of(new byte[] {2, 1, 1})).madeOf(before, test)).isTrue();
        assertThat(ProbeTarget.State.of(CipData.of(new byte[] {2, 3, 1})).madeOf(before, test)).isFalse();
        assertThat(ProbeTarget.State.of(CipData.of(new byte[] {2})).madeOf(before, test)).isFalse();
    }

    @Test
    void aRefusedWriteChangesNothing() throws IOException {
        accept.set(n -> false);
        CliRun r = site.run("--yes", "probe-write", device, "--tag", "Counter", "--file", "f.json");
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(outcomes(report("f.json"))).containsEntry("write Counter", "fail");
        assertThat(report("f.json")).containsEntry("notRestored", List.of());
        assertThat(integer("Counter")).isEqualTo(7);
    }

    @Test
    void theRestoreRunsWhenTheAuditTrailCannotBeWritten() throws IOException {
        Path audit = dir.resolve("state/audit.jsonl");
        accept.set(n -> {
            if (n == 1) {
                try {
                    Files.delete(audit);
                    Files.createDirectory(audit);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
            return true;
        });
        CliRun r = site.run("--yes", "probe-write", device, "--tag", "Counter", "--file", "a.json");
        assertThat(r.code()).as(r.err()).isEqualTo(1);
        assertThat(writes).hasValue(2);
        assertThat(integer("Counter")).isEqualTo(7);
        assertThat(String.valueOf(report("a.json").get("notRun"))).contains("the audit trail cannot be written");
    }

    // ---- lost answers, a lost network and files

    @Test
    void theRestoreRunsWhenTheAnswerOfTheWriteIsLost() throws IOException {
        AtomicInteger seen = new AtomicInteger();
        try (Relay relay = new Relay(device, s -> s == 0x4D && seen.incrementAndGet() == 1 ? Relay.Reply.CUT
                : Relay.Reply.PASS)) {
            CliRun r = site.run("--yes", "probe-write", relay.address(), "--tag", "Counter", "--file", "la.json");
            assertThat(r.code()).as(r.err()).isEqualTo(6);
            assertThat(outcomes(report("la.json"))).containsEntry("write Counter", "no-answer")
                    .containsEntry("write-by-instance Counter", "pass");
            assertThat(report("la.json")).containsEntry("notRestored", List.of());
            assertThat(integer("Counter")).isEqualTo(7);
        }
    }

    @Test
    void aConnectionThatClosesBeforeTheWritesIsNoValueThatMoves() throws IOException {
        AtomicInteger reads = new AtomicInteger();
        // The plan reads once, and the look at the values begins with the next read.
        try (Relay relay = new Relay(device, s -> s == 0x4C && reads.incrementAndGet() % 2 == 1 && reads.get() < 4
                ? Relay.Reply.CUT : Relay.Reply.PASS)) {
            CliRun r = site.run("--yes", "probe-write", relay.address(), "--tag", "Counter", "--file", "cb.json");
            assertThat(r.code()).as(r.out() + r.err()).isZero();
            assertThat(outcomes(report("cb.json"))).containsEntry("write Counter", "pass");
        }
        reads.set(0);
        try (Relay relay = new Relay(device, s -> s == 0x4C && reads.incrementAndGet() > 1 ? Relay.Reply.CUT
                : Relay.Reply.PASS)) {
            CliRun r = site.run("--yes", "probe-write", relay.address(), "--tag", "Counter", "--file", "cc.json");
            assertThat(String.valueOf(report("cc.json").get("notRun"))).as(r.err()).contains("cannot be read again")
                    .doesNotContain("something else controls it");
        }
        assertThat(integer("Counter")).isEqualTo(7);
    }

    @Test
    void theRestoreCountsWhenOnlyItsAnswerIsLost() throws IOException {
        AtomicInteger seen = new AtomicInteger();
        try (Relay relay = new Relay(device, s -> s == 0x4D && seen.incrementAndGet() == 2 ? Relay.Reply.CUT
                : Relay.Reply.PASS)) {
            CliRun r = site.run("--yes", "probe-write", relay.address(), "--tag", "Counter", "--file", "lr.json");
            assertThat(report("lr.json")).as(r.err()).containsEntry("notRestored", List.of());
            assertThat(integer("Counter")).isEqualTo(7);
        }
    }

    @Test
    void aLostNetworkIsReportedForTheTargetThatWasWritten() throws IOException {
        try (Relay relay = new Relay(device, s -> s == 0x4D ? Relay.Reply.DEAD : Relay.Reply.PASS)) {
            CliRun r = site.run("--yes", "probe-write", relay.address(), "--tag", "Counter", "--tag", "Speed",
                    "--reset", "--file", "ln.json");
            assertThat(r.code()).as(r.err()).isEqualTo(6);
            assertThat(r.err()).contains("NOT RESTORED: Counter, value before 7").doesNotContain("RESTORED: Speed");
            assertThat(String.valueOf(report("ln.json").get("notRun"))).contains("reset");
            assertThat(writes).hasValue(1);
        }
    }

    @Test
    void aWriteThatTheDeviceTakesLateIsReported() throws IOException {
        server.close();
        AtomicInteger n = new AtomicInteger();
        server = EthipServer.builder().bindAddress(new InetSocketAddress("127.0.0.1", 0))
                .identity(new DeviceIdentity(1, 14, 54, 20, 11, 0, 4242, "Test PLC", 3)).tags(tags)
                .policy(WritePolicy.builder().allowAllTags().build())
                .writeHandler(q -> {
                    // The first write gets no answer in time. It takes effect during the checks of the next target.
                    boolean first = n.incrementAndGet() == 1;
                    if (q instanceof WriteRequest.Tag t && t.name().equals("Speed")) {
                        tags.set("Counter", TagValue.of(CipType.DINT, 8));
                    }
                    return first ? new CompletableFuture<>() : CompletableFuture.completedFuture(false);
                }).build();
        server.start();
        CliRun r = site.run("--yes", "--timeout", "300ms", "probe-write", "127.0.0.1:" + server.address().getPort(),
                "--tag", "Counter", "--tag", "Speed", "--reset", "--file", "lt.json");
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(r.err()).contains("NOT RESTORED: Counter, value before 7", "at the end of the checks");
        assertThat(integer("Counter")).isEqualTo(8);
        assertThat(outcomes(report("lt.json"))).doesNotContainKey("reset");
    }

    /** A server that answers no write but the ones of this rule, and runs an action at each one. */
    private String silentServer(java.util.function.IntPredicate answers, java.util.function.IntConsumer action) {
        server.close();
        server = EthipServer.builder().bindAddress(new InetSocketAddress("127.0.0.1", 0))
                .identity(new DeviceIdentity(1, 14, 54, 20, 11, 0, 4242, "Test PLC", 3)).tags(tags)
                .policy(WritePolicy.builder().allowAllTags().build())
                .writeHandler(q -> {
                    int n = writes.incrementAndGet();
                    action.accept(n);
                    return answers.test(n) ? CompletableFuture.completedFuture(true) : new CompletableFuture<>();
                }).build();
        server.start();
        return "127.0.0.1:" + server.address().getPort();
    }

    @Test
    void aLateWriteIsReportedAlsoWhenTheNetworkIsLostAfterIt() throws IOException {
        AtomicInteger reads = new AtomicInteger();
        // After the write without an answer: the first read gives 7, the second one the late 8, the last one is lost.
        try (Relay relay = new Relay(silentServer(n -> false, n -> { }), s -> {
            if (s != 0x4C || writes.get() == 0) {
                return Relay.Reply.PASS;
            }
            int n = reads.incrementAndGet();
            if (n == 1) {
                tags.set("Counter", TagValue.of(CipType.DINT, 8));
            }
            return n > 2 ? Relay.Reply.DEAD : Relay.Reply.PASS;
        })) {
            CliRun r = site.run("--yes", "--timeout", "500ms", "probe-write", relay.address(), "--tag", "Counter",
                    "--file", "ll.json");
            assertThat(outcomes(report("ll.json"))).as(r.err()).containsEntry("write Counter", "no-answer")
                    .containsEntry("write-by-instance Counter", "fail");
            assertThat(r.err()).contains("NOT RESTORED: Counter, value before 7", "cannot be read");
            assertThat(r.code()).isEqualTo(6);
            assertThat(writes).hasValue(1);
        }
    }

    @Test
    void aWriteWithoutAnAnswerIsNotProvenByALostLastRead() throws IOException {
        AtomicInteger reads = new AtomicInteger();
        // Only the settle read after the write passes: the device can still take the write.
        try (Relay relay = new Relay(silentServer(n -> false, n -> { }), s -> s == 0x4C && writes.get() > 0
                && reads.incrementAndGet() > 1 ? Relay.Reply.DEAD : Relay.Reply.PASS)) {
            CliRun r = site.run("--yes", "--timeout", "500ms", "probe-write", relay.address(), "--tag", "Counter",
                    "--file", "lp.json");
            assertThat(r.err()).contains("NOT RESTORED: Counter, value before 7");
            assertThat(r.code()).isEqualTo(6);
        }
    }

    @Test
    void aLateWriteInFragmentsIsReportedWithEveryElement() throws IOException {
        // The fifth write is the one in fragments. The device takes it during the write of the next target.
        String address = silentServer(n -> n != 5, n -> {
            if (n == 6) {
                tags.set("Long", new TagValue(java.util.Collections.nCopies(600,
                        new CipValue.Integral(CipType.INT, 1))));
            }
        });
        CliRun r = site.run("--yes", "--timeout", "500ms", "probe-write", address, "--tag", "Long", "--tag", "Speed",
                "--file", "lf.json");
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(r.err()).contains("NOT RESTORED: Long, value before [" + "0, ".repeat(499) + "0]");
        assertThat((List<?>) report("lf.json").get("notRestored")).hasSize(1);
    }

    @Test
    void aWriteInFragmentsThatStopsInTheMiddleIsPutBack() throws IOException {
        TagValue before = tags.get("Long");
        List<Boolean> partial = new ArrayList<>();
        // One write and one restore, by name and by instance, then the fragments: the second one is refused.
        accept.set(n -> {
            if (n == 6) {
                partial.add(!tags.get("Long").equals(before));
            }
            return n != 6;
        });
        CliRun r = site.run("--yes", "probe-write", device, "--tag", "Long", "--file", "fr.json");
        assertThat(partial).as("the device holds the first fragment").containsExactly(true);
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(outcomes(report("fr.json"))).containsEntry("write-fragments Long", "fail");
        assertThat(report("fr.json")).containsEntry("notRestored", List.of());
        assertThat(tags.get("Long")).isEqualTo(before);
    }

    @Test
    void theReportHoldsEveryOctetToPutBack() throws IOException {
        List<StructureMember> members = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            members.add(StructureMember.atomic("M" + i, CipType.DINT, 4 * i));
        }
        tags.define("Recipe", new StructureDefinition(0x124, "Recipe", 0x4322, 800, members), 1);
        accept.set(n -> n == 1);
        CliRun r = site.run("--yes", "probe-write", device, "--tag", "Recipe", "--file", "big.json");
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(r.err()).containsPattern("NOT RESTORED: Recipe, value before .*0{1600}");
        assertThat(String.valueOf(report("big.json").get("targets"))).containsPattern("0{1600}");
        assertThat(String.valueOf(report("big.json").get("notRestored"))).containsPattern("0{1600}");
        // The first elements of an array, and all those of the write in fragments.
        accept.set(n -> true);
        site.run("--yes", "probe-write", device, "--tag", "Long", "--file", "long.json");
        assertThat((List<?>) report("long.json").get("targets")).hasSize(2);
        assertThat(String.valueOf(report("long.json").get("targets"))).contains("0, ".repeat(499));
    }

    @Test
    void targetsThatOverlapArePutBack() throws IOException {
        TagValue array = tags.get("Long");
        TagValue pump = tags.get("Pump");
        CliRun r = site.run("--yes", "probe-write", device, "--tag", "Long", "--tag", "Long[0]", "--tag", "Pump",
                "--tag", "Pump.Speed", "--tag", "Pump.Hours", "--file", "ov.json");
        assertThat(r.code()).as(r.out() + r.err()).isZero();
        assertThat(outcomes(report("ov.json"))).containsEntry("write Long[0]", "pass")
                .containsEntry("write Pump.Speed", "pass");
        assertThat(tags.get("Long")).isEqualTo(array);
        assertThat(tags.get("Pump")).isEqualTo(pump);
        try (PcccDevice plc = new PcccDevice()) {
            plc.files.put(7, PcccDevice.hex("0700"));
            plc.typed.put(7, PcccDevice.hex("420700"));
            site.run("--yes", "--originator", "65534:1", "probe-write", plc.address(), "--pccc", "N7:0", "--plc5",
                    "N7:0", "--file", "ov2.json");
            assertThat(String.valueOf(report("ov2.json").get("notRun"))).contains("named twice");
            assertThat(plc.files.get(7)).isEqualTo(PcccDevice.hex("0700"));
        }
    }

    @Test
    void nothingIsWrittenWithoutAFileForTheReport() throws IOException {
        Files.writeString(dir.resolve("plain"), "x");
        CliRun r = site.run("--yes", "probe-write", device, "--tag", "Counter", "--reset", "--file", "plain/r.json");
        assertThat(r.code()).as(r.err()).isEqualTo(1);
        assertThat(r.err()).contains("cannot write");
        assertThat(writes).hasValue(0);
    }

    @Test
    void theValuesToPutBackAreShownWhenTheLastReportCannotBeWritten() {
        Path file = dir.resolve("sub/r.json");
        accept.set(n -> {
            if (n == 1) {
                try {
                    Files.delete(file);
                    Files.createDirectories(file.resolve("x"));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
            return n == 1;
        });
        CliRun r = site.run("--yes", "probe-write", device, "--tag", "Counter", "--file", "sub/r.json");
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(r.err()).contains("NOT RESTORED: Counter, value before 7", "cannot write")
                .doesNotContain("report written");
    }

    @Test
    void aValueThatIsNotBackIsWorseThanAnAuditLine() {
        Path audit = dir.resolve("state/audit.jsonl");
        accept.set(n -> {
            if (n == 1) {
                try {
                    Files.delete(audit);
                    Files.createDirectory(audit);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
            return n == 1;
        });
        CliRun r = site.run("--yes", "probe-write", device, "--tag", "Counter", "--file", "wa.json");
        assertThat(r.err()).contains("NOT RESTORED: Counter");
        assertThat(r.code()).isEqualTo(6);
    }

    @Test
    void probeWriteEndsWhenTheDeviceDoesNotAnswer() throws IOException {
        for (String[] what : new String[][] {{"--tag", "Counter"}, {"--reset"}}) {
            List<String> args = new ArrayList<>(List.of("--yes", "probe-write", "127.0.0.1:1", "--file", "no.json"));
            args.addAll(List.of(what));
            assertThat(site.run(args.toArray(String[]::new)).code()).isEqualTo(3);
        }
        assertThat(dir.resolve("no.json")).doesNotExist();
        // A dry run gives the exit code of its reads, and never a file.
        CliRun dry = site.run("--dry-run", "probe-write", device, "--tag", "Pump.Nope", "--file", "no.json");
        assertThat(dry.err()).contains("no write is possible", "there is no report");
        assertThat(dir.resolve("no.json")).doesNotExist();
    }

    /** The end of a real process: the shutdown hook lets the command put the value back and write its report. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {1, 2})
    void theRestoreRunsWhenTheProcessIsStopped(int request) throws Exception {
        AtomicReference<Process> process = new AtomicReference<>();
        CompletableFuture<Void> started = new CompletableFuture<>();
        accept.set(n -> {
            // The first request is the write, the second one its restore.
            if (n == request) {
                started.join();
                process.get().destroy();
            }
            return true;
        });
        ProcessBuilder b = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), "com.monindo.protocol.ethip.cli.Main", "--yes",
                "probe-write", device, "--tag", "Counter", "--tag", "Speed", "--file", "s.json")
                .directory(dir.toFile()).redirectErrorStream(true).redirectOutput(dir.resolve("s.txt").toFile());
        b.environment().put("ETHIP_STATE_DIR", dir.resolve("state").toString());
        b.environment().put("ETHIP_CONFIG_DIR", dir.resolve("config").toString());
        process.set(b.start());
        started.complete(null);
        assertThat(process.get().waitFor(60, TimeUnit.SECONDS)).isTrue();
        assertThat(process.get().exitValue()).isEqualTo(143);
        assertThat(Files.readString(dir.resolve("s.txt"))).contains("putting the earlier values back");
        assertThat(integer("Counter")).isEqualTo(7);
        assertThat(writes).hasValue(2);
        assertThat(String.valueOf(report("s.json").get("notRun"))).contains("the run was stopped");
        assertThat(report("s.json")).containsEntry("notRestored", List.of());
    }

    @Test
    void aTestValueAlwaysDiffers() {
        for (CipType t : CipType.values()) {
            List<TagValue> values = switch (t) {
                case BOOL -> List.of(TagValue.of(new CipValue.Bool(true)));
                case REAL, LREAL -> List.of(TagValue.of(new CipValue.Floating(t, 1.5)));
                case SINT, INT, DINT, LINT -> List.of(TagValue.of(t, 0),
                        TagValue.of(t, Long.MAX_VALUE >> 64 - 8 * t.size()));
                default -> List.of(TagValue.of(t, 0), TagValue.of(t, -1L >>> 64 - 8 * t.size()));
            };
            for (TagValue v : values) {
                assertThat(ProbeTarget.next(v, false)).as(t + " " + v).isPresent().get().isNotEqualTo(v);
            }
        }
        for (double d : new double[] {Double.NaN, Double.POSITIVE_INFINITY, 1e30}) {
            assertThat(ProbeTarget.next(TagValue.of(new CipValue.Floating(CipType.REAL, (float) d)), false)).isEmpty();
        }
    }

    // ---- PCCC, attributes and I/O

    @Test
    void probeWritePutsPcccValuesBack() throws IOException {
        try (PcccDevice plc = new PcccDevice()) {
            plc.files.put(7, PcccDevice.hex("ff7f"));
            plc.files.put(8, PcccDevice.hex("0000c03f"));
            plc.files.put(3, PcccDevice.hex("0580"));
            // The text "abc": its length, then the characters in the order of the controller.
            byte[] text = java.util.Arrays.copyOf(PcccDevice.hex("030062610063"), 84);
            plc.files.put(9, text);
            Map<Integer, byte[]> before = Map.copyOf(plc.files);
            CliRun r = site.run("--yes", "--originator", "65534:1", "probe-write", plc.address(), "--pccc", "N7:0",
                    "--pccc", "F8:0", "--pccc", "B3:0", "--pccc", "ST9:0", "--file", "slc.json");
            assertThat(outcomes(report("slc.json"))).as(r.err()).containsEntry("pccc-write N7:0", "pass")
                    .containsEntry("pccc-write F8:0", "pass").containsEntry("pccc-write B3:0", "pass")
                    .containsEntry("pccc-write-strings ST9:0", "pass");
            assertThat(plc.writes).hasValue(8);
            before.forEach((file, octets) -> assertThat(plc.files.get(file)).as("file " + file).isEqualTo(octets));
            assertThat((List<?>) report("slc.json").get("notRestored")).isEmpty();
        }
    }

    @Test
    void probeWritePutsPlc5ValuesBack() throws IOException {
        try (PcccDevice plc = new PcccDevice()) {
            plc.typed.put(7, PcccDevice.hex("420700"));
            plc.typed.put(8, PcccDevice.hex("94080000c03f"));
            Map<Integer, byte[]> before = Map.copyOf(plc.typed);
            CliRun r = site.run("--yes", "--originator", "65534:1", "probe-write", plc.address(), "--plc5", "N7:0",
                    "--plc5", "F8:0", "--file", "plc5.json");
            assertThat(outcomes(report("plc5.json"))).as(r.err()).containsEntry("plc5-write-typed N7:0", "pass")
                    .containsEntry("plc5-write-words N7:0", "pass").containsEntry("plc5-write-typed F8:0", "pass");
            assertThat(plc.writes).hasValue(6);
            before.forEach((file, octets) -> assertThat(plc.typed.get(file)).as("file " + file).isEqualTo(octets));
        }
    }

    @Test
    void aPlc5CanHaveOneFamilyOfCommandsOnly() throws IOException {
        for (String way : List.of("plc5-write-words", "plc5-write-typed")) {
            boolean words = way.equals("plc5-write-words");
            try (PcccDevice plc = new PcccDevice()) {
                plc.typed.put(7, PcccDevice.hex("420700"));
                plc.refused.addAll(words ? List.of(0x67, 0x68) : List.of(0x00, 0x01));
                CliRun r = site.run("--yes", "--originator", "65534:1", "probe-write", plc.address(), "--plc5", "N7:0",
                        "--file", way + ".json");
                assertThat(outcomes(report(way + ".json"))).as(r.err()).containsEntry(way + " N7:0", "pass");
                assertThat(String.valueOf(report(way + ".json").get("notRun"))).contains(
                        words ? "plc5-write-typed N7:0" : "plc5-write-words N7:0");
                assertThat(plc.writes).hasValue(2);
                assertThat(plc.typed.get(7)).isEqualTo(PcccDevice.hex("420700"));
            }
        }
    }

    @Test
    void probeReadsPcccDataAndWritesNothing() throws IOException {
        try (PcccDevice plc = new PcccDevice()) {
            plc.files.put(7, PcccDevice.hex("2a00"));
            plc.files.put(9, java.util.Arrays.copyOf(PcccDevice.hex("030062610063"), 84));
            CliRun r = site.run("--read-only", "--originator", "65534:1", "probe", plc.address(), "--no-connections",
                    "--pccc", "N7:0", "--pccc", "ST9:0", "--file", "pr.json");
            Map<String, Object> report = report("pr.json");
            assertThat(outcomes(report)).as(r.err()).containsEntry("pccc N7:0 slc", "pass")
                    .containsEntry("pccc N7:0 plc5-typed", "not-applicable").containsEntry("pccc ST9:0 slc", "pass");
            assertThat(String.valueOf(report.get("checks"))).contains("42", "'abc'");
            assertThat(plc.writes).hasValue(0);
        }
    }

    @Test
    void probeWriteWritesTheOctetsThatAnAttributeHas() throws IOException {
        server.close();
        var assembly = new com.monindo.protocol.ethip.server.AssemblyObject(150, 4);
        assembly.data(CipData.of(new byte[] {1, 2, 3, 4}));
        server = EthipServer.builder().bindAddress(new InetSocketAddress("127.0.0.1", 0)).assembly(assembly)
                .identity(new DeviceIdentity(1, 12, 54, 20, 11, 0, 4242, "Test adapter", 3))
                .policy(WritePolicy.builder().allowAssembly(150).build())
                .onAssemblyWrite(i -> writes.incrementAndGet()).callbackExecutor(Runnable::run).build();
        server.start();
        String address = "127.0.0.1:" + server.address().getPort();
        CliRun r = site.run("--yes", "probe-write", address, "--attribute", "assembly/150/3", "--file", "at.json");
        assertThat(r.code()).as(r.out() + r.err()).isZero();
        assertThat(outcomes(report("at.json"))).containsValue("pass").doesNotContainValue("fail");
        assertThat(writes.get()).isPositive();
        assertThat(assembly.data().bytes()).containsExactly(1, 2, 3, 4);
    }

    @Test
    void anIoOptionThatIsWrongIsAUsageError() {
        for (String wrong : List.of("input-only:152:100", "exclusive-owner:150:100:4", "input-only:152:100:4:x",
                "input-only:152:100:4:151:1")) {
            assertThat(site.run("--originator", "65534:1", "probe", device, "--io", wrong).code()).as(wrong)
                    .isEqualTo(2);
        }
        CliRun r = site.run("--originator", "65534:1", "probe", device, "--io", "input-only:152:100:4:151", "--file",
                dir.resolve("cfg.json").toString());
        assertThat(r.code()).as(r.err()).isEqualTo(6);
    }

    @Test
    void theUserGivesThePacketIntervalOfTheIoChecks() throws IOException {
        for (String wrong : List.of("0ms", "11s", "fast")) {
            CliRun r = site.run("--originator", "65534:1", "probe", device, "--io", "input-only:152:100:4", "--rpi", wrong);
            assertThat(r.code()).as(wrong).isEqualTo(2);
            assertThat(r.err()).contains("--rpi is a duration up to 10s");
        }
        for (String type : List.of("input-only", "listen-only")) {
            try (Relay relay = new Relay(device, s -> Relay.Reply.PASS)) {
                site.run("--yes", "--originator", "65534:1", "probe", relay.address(), "--io", type + ":152:100:4", "--rpi",
                        "37ms", "--file", type + ".json");
                assertThat(relay.intervals).as(type).contains(List.of(37_000, 37_000));
            }
        }
    }

    @Test
    void aListenOnlyConnectionPassesTheSafetyGate() throws IOException {
        String[] listen = {"--originator", "65534:1", "probe", "", "--io", "listen-only:153:100:4", "--file", "lo.json"};
        Path audit = dir.resolve("state/audit.jsonl");
        try (Relay relay = new Relay(device, s -> Relay.Reply.PASS)) {
            listen[3] = relay.address();
            List<String> locked = new ArrayList<>(List.of("--read-only", "--yes"));
            locked.addAll(List.of(listen));
            CliRun r = site.run(locked.toArray(String[]::new));
            assertThat(r.code()).as(r.err()).isEqualTo(5);
            assertThat(r.err()).contains("read-only", "Nothing was sent");
            // No terminal, then the answer no.
            assertThat(site.run(listen).code()).isEqualTo(5);
            site.answer = Optional.of(false);
            r = site.run(listen);
            assertThat(r.code()).isEqualTo(5);
            assertThat(r.err()).contains("can stop the data of the originator that owns it");
            assertThat(site.questions).last().asString().contains("listen-only:153:100:4");
            assertThat(relay.services).isEmpty();
            assertThat(audit).doesNotExist();
            assertThat(dir.resolve("lo.json")).doesNotExist();
        }
        List<String> dry = new ArrayList<>(List.of("--dry-run"));
        listen[3] = device;
        dry.addAll(List.of(listen));
        assertThat(site.run(dry.toArray(String[]::new)).err()).contains("dry run: would", "listen-only:153:100:4");
        assertThat(String.valueOf(report("lo.json").get("notRun"))).contains("--dry-run is given");
        assertThat(audit).doesNotExist();
        // The device has no such point: the refused request has its line in the audit trail.
        site.answer = Optional.of(true);
        site.run(listen);
        assertThat(outcomes(report("lo.json"))).containsEntry("io listen-only:153:100:4", "fail");
        assertThat(Files.readString(audit)).contains("io-listen-only", "listen-only:153:100:4");
        // input-only needs no question.
        int asked = site.questions.size();
        site.run("--read-only", "--originator", "65534:1", "probe", device, "--io", "input-only:152:100:4", "--file",
                "in.json");
        assertThat(site.questions).hasSize(asked);
        assertThat(outcomes(report("in.json"))).containsKey("io input-only:152:100:4");
    }

    @Test
    void aListenOnlyConnectionNeedsTheAuditTrail() throws IOException {
        Files.createDirectories(dir.resolve("state/audit.jsonl"));
        try (Relay relay = new Relay(device, s -> Relay.Reply.PASS)) {
            CliRun r = site.run("--yes", "--originator", "65534:1", "probe", relay.address(), "--io",
                    "listen-only:153:100:4");
            assertThat(r.code()).as(r.err()).isEqualTo(1);
            assertThat(relay.services).isEmpty();
        }
    }

    @Test
    void probeReportsARefusedIoConnection() throws IOException {
        CliRun r = site.run("--read-only", "--originator", "65534:1", "probe", device, "--io",
                "input-only:152:100:4", "--file", "io.json");
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(outcomes(report("io.json"))).containsEntry("io input-only:152:100:4", "fail")
                .containsEntry("io input-only:152:100:4 multicast", "fail");
        assertThat(writes).hasValue(0);
    }

    // ---- actions that disturb the device

    private String adapter(WritePolicy policy, Runnable onReset, int port) {
        server = EthipServer.builder().bindAddress(new InetSocketAddress("127.0.0.1", port))
                .identity(new DeviceIdentity(1, 12, 54, 20, 11, 0, 4242, "Test adapter", 3)).policy(policy)
                .onReset(onReset).build();
        server.start();
        return "127.0.0.1:" + server.address().getPort();
    }

    @Test
    void probeWriteWaitsUntilTheDeviceIsBackAfterAReset() throws IOException {
        server.close();
        WritePolicy policy = WritePolicy.builder().allowReset().build();
        AtomicInteger resets = new AtomicInteger();
        AtomicReference<Thread> restart = new AtomicReference<>();
        String address = adapter(policy, () -> {
            resets.incrementAndGet();
            EthipServer old = server;
            int port = old.address().getPort();
            restart.set(Thread.ofPlatform().start(() -> {
                old.close();
                try {
                    Thread.sleep(2_500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                adapter(policy, resets::incrementAndGet, port);
            }));
        }, 0);
        CliRun r = site.run("--yes", "--timeout", "500ms", "probe-write", address, "--reset", "--file", "rs.json");
        assertThat(r.code()).as(r.out() + r.err()).isZero();
        assertThat(outcomes(report("rs.json"))).containsEntry("reset", "pass");
        assertThat(String.valueOf(report("rs.json").get("checks"))).contains("the device is back");
        assertThat(resets).hasValue(1);
        assertThat(r.err()).contains("the reset stops the device");
        assertThat(restart.get().isAlive()).isFalse();
    }

    @Test
    void noActionRunsWithoutTheAuditTrail() throws IOException {
        server.close();
        AtomicInteger resets = new AtomicInteger();
        String address = adapter(WritePolicy.builder().allowReset().build(), resets::incrementAndGet, 0);
        // A directory in place of the file: no user can write it, root included.
        Files.createDirectories(dir.resolve("state/audit.jsonl"));
        CliRun r = site.run("--yes", "probe-write", address, "--reset", "--file", "ar.json");
        assertThat(r.code()).as(r.err()).isEqualTo(1);
        assertThat(outcomes(report("ar.json"))).containsEntry("reset", "fail");
        CliRun o = site.run("--yes", "--originator", "65534:1", "probe-write", address, "--outputs", "150:4",
                "--input", "100:4", "--reset", "--file", "ao.json");
        assertThat(o.code()).as(o.err()).isEqualTo(1);
        assertThat(outcomes(report("ao.json"))).containsEntry("outputs 150:4 idle", "fail")
                .doesNotContainKey("reset");
        assertThat(resets).hasValue(0);
    }

    @Test
    void probeWriteReportsARefusedReset() throws IOException {
        server.close();
        AtomicInteger resets = new AtomicInteger();
        String address = adapter(WritePolicy.denyAll(), resets::incrementAndGet, 0);
        CliRun r = site.run("--yes", "probe-write", address, "--reset", "--file", "rr.json");
        assertThat(outcomes(report("rr.json"))).as(r.err()).containsKey("reset").doesNotContainEntry("reset", "pass");
        assertThat(resets).hasValue(0);
    }

    @Test
    void probeWriteReportsRefusedOutputs() throws IOException {
        CliRun r = site.run("--yes", "--originator", "65534:1", "probe-write", device, "--outputs", "150:4",
                "--input", "100:4", "--data", "01020304", "--file", "ou.json");
        assertThat(r.code()).as(r.err()).isEqualTo(6);
        assertThat(outcomes(report("ou.json"))).containsEntry("outputs 150:4 idle", "fail")
                .doesNotContainKey("outputs 150:4 run");
        assertThat(String.valueOf(report("ou.json").get("notRun"))).contains("outputs 150:4 run");
    }

    @Test
    void theActionsNeedTheirOptionsAndAConfirmation() {
        for (String[] wrong : new String[][] {{"--outputs", "150:4"}, {"--input", "100:4"}, {"--data", "00"},
            {"--outputs", "150:4", "--input", "100:4", "--data", "00"}, {"--outputs", "x", "--input", "100:4"},
            {"--outputs", "150:99999", "--input", "100:4"}}) {
            List<String> args = new ArrayList<>(List.of("--yes", "--originator", "65534:1", "probe-write", device));
            args.addAll(List.of(wrong));
            assertThat(site.run(args.toArray(String[]::new)).code()).as(String.join(" ", wrong)).isEqualTo(2);
        }
        assertThat(site.run("probe-write", device, "--reset").code()).isEqualTo(5);
        assertThat(site.run("--yes", "--read-only", "probe-write", device, "--reset").code()).isEqualTo(5);
        CliRun dry = site.run("--dry-run", "probe-write", device, "--reset", "--tag", "Counter");
        assertThat(dry.code()).isZero();
        assertThat(dry.err()).contains("dry run: would reset identity/1");
        assertThat(writes).hasValue(0);
    }
}
