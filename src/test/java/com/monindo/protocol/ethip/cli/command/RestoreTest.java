package com.monindo.protocol.ethip.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.TestSite;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code restore}: the named values of a snapshot, and nothing else. */
class RestoreTest {

    @TempDir
    private Path dir;
    private TestSite site;

    @BeforeEach
    void start() {
        site = new TestSite(dir);
        assertThat(site.run("snapshot", site.device(), "--file", "s.json").code()).isZero();
        site.tags.set("Counter", TagValue.of(CipType.DINT, 50));
        site.tags.set("Program:Main.Level", TagValue.of(CipType.DINT, 60));
    }

    @AfterEach
    void stop() {
        site.close();
    }

    @Test
    void itWritesTheNamedTagsOnlyAndUndoTakesItBack() {
        CliRun r = site.run("--yes", "restore", site.device(), "s.json", "counter", "Speed", "Run");
        assertThat(r.code()).as(r.err()).isZero();
        assertThat(r.out()).contains("\"sent\": true", "\"before\": 50", "\"value\": 7", "\"Speed\"", "\"Run\"");
        assertThat(site.integer("Counter")).isEqualTo(7);
        assertThat(site.integer("Program:Main.Level")).as("not named").isEqualTo(60);
        assertThat(site.run("--yes", "undo").code()).isZero();
        assertThat(site.integer("Counter")).isEqualTo(50);
        assertThat(site.run("--yes", "restore", site.device(), "s.json", "Speed").err()).contains("Nothing was sent");
    }

    @Test
    void itPassesTheSafetyGate() {
        assertThat(site.run("restore", site.device(), "s.json", "Counter").code()).isEqualTo(5);
        assertThat(site.run("--read-only", "--yes", "restore", site.device(), "s.json", "Counter").code())
                .isEqualTo(5);
        assertThat(site.run("--dry-run", "restore", site.device(), "s.json", "Counter").out())
                .contains("\"sent\": false", "\"value\": 7");
        assertThat(site.integer("Counter")).isEqualTo(50);
    }

    @Test
    void aWrongNameOrTypeSendsNothing() throws IOException {
        for (String wrong : new String[] {"NoSuchTag", "Text", "Arr"}) {
            assertThat(site.run("--yes", "restore", site.device(), "s.json", "Counter", wrong).code()).as(wrong)
                    .isEqualTo(2);
        }
        assertThat(site.run("--yes", "restore", site.device(), "s.json").code()).as("no name").isEqualTo(2);
        Files.writeString(dir.resolve("t.json"), Files.readString(dir.resolve("s.json")).replace("\"DINT\"",
                "\"INT\""));
        assertThat(site.run("--yes", "restore", site.device(), "t.json", "Counter").code()).isEqualTo(5);
        assertThat(site.integer("Counter")).isEqualTo(50);
    }

    @Test
    void anotherDeviceNeedsItsOption() throws IOException {
        Files.writeString(dir.resolve("o.json"), Files.readString(dir.resolve("s.json")).replace(
                "\"serialNumber\": 99", "\"serialNumber\": 98"));
        CliRun r = site.run("--yes", "restore", site.device(), "o.json", "Counter");
        assertThat(r.code()).isEqualTo(5);
        assertThat(r.err()).contains("serialNumber", "--other-device");
        assertThat(site.integer("Counter")).isEqualTo(50);
        assertThat(site.run("--yes", "restore", site.device(), "o.json", "Counter", "--other-device").code())
                .isZero();
        assertThat(site.integer("Counter")).isEqualTo(7);
    }

    @Test
    void aLostDeviceGivesTheValuesThatAreNotBack() throws IOException {
        AtomicInteger writes = new AtomicInteger();
        try (Relay relay = new Relay(site.device(), s -> s == 0x4D && writes.incrementAndGet() == 2
                ? Relay.Reply.DEAD : Relay.Reply.PASS)) {
            CliRun r = site.run("--yes", "restore", relay.address(), "s.json", "Counter", "Program:Main.Level");
            assertThat(r.code()).as(r.err()).isEqualTo(3);
            assertThat(r.out()).contains("\"target\": \"Program:Main.Level\"").doesNotContain(
                    "\"target\": \"Counter\"");
        }
    }
}
