package com.monindo.protocol.ethip.cli.command;

import java.util.List;
import com.monindo.protocol.ethip.server.logix.StructureMember;
import com.monindo.protocol.ethip.server.logix.StructureDefinition;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.CipData;
import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.TestSite;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The commands against a real server on loopback. */
class CommandsTest {

    @TempDir
    private Path directory;

    private TestSite site;
    private String d;

    @BeforeEach
    void start() {
        site = new TestSite(directory);
        d = site.device();
    }

    @AfterEach
    void stop() {
        site.close();
    }

    private String ok(String... args) {
        CliRun r = site.run(args);
        assertThat(r.code()).as(r.err() + r.out()).isZero();
        return r.out();
    }

    @Test
    void find() {
        assertThat(ok("identify", d)).contains("\"productName\": \"Test PLC\"").contains("\"revision\": \"20.11\"");
        assertThat(ok("identify", d, "--output", "table")).contains("Test PLC");
        assertThat(ok("discover", "--broadcast", d, "--wait", "300ms")).contains("Test PLC");
        assertThat(ok("ping", d, "--count", "2")).contains("\"answered\": 2");
        assertThat(ok("chassis", d, "--slots", "2")).contains("\"slot\": 0").contains("Test PLC");
        assertThat(ok("identify", d, "--slot", "0")).contains("\"device\": \"" + d + "/1,0\"").contains("Test PLC");
        assertThat(site.run("network", d).out()).contains("speedMbps");
        assertThat(site.run("objects", d).code()).isIn(0, 4);
        assertThat(ok("doctor", "--broadcast", d)).contains("1 device(s) answered");
        CliRun bad = site.run("doctor");
        assertThat(bad.code()).isEqualTo(6);
        assertThat(bad.out()).contains("\"ok\": false");
        assertThat(site.run("discover").err()).contains("--broadcast");
    }

    @Test
    void structuresShowTheirMembers() throws Exception {
        StructureDefinition motor = new StructureDefinition(0x200, "Motor", 0x4321, 12, List.of(
                new StructureMember("Speed", 0x00C4, 0, 0, null), new StructureMember("Ratio", 0x00CA, 0, 4, null),
                new StructureMember("Limits", 0x20C3, 2, 8, null)));
        site.tags.define("Motor", motor, 0);
        byte[] octets = {(byte) 0xDC, 5, 0, 0, (byte) 0xCD, (byte) 0xCC, (byte) 0xCC, 0x3D, 1, 0, 2, 0};
        site.tags.set("Motor", TagValue.of(new CipValue.Structure(0x4321, CipData.of(octets))));
        assertThat(ok("read", d, "Motor")).contains("\"type\": \"Motor\"").contains("\"name\": \"Speed\"")
                .contains("1500").contains("0.1").doesNotContain("0.10000000");
        assertThat(ok("read", d, "Motor", "--output", "table"))
                .contains("Motor{Speed=1500, Ratio=0.1, Limits=[1, 2]}");
        assertThat(ok("read", d, "Text")).contains("\"type\": \"STRING\"").contains("\"text\": \"\"");
        ok("snapshot", d, "--file", "before.json");
        assertThat(Files.readString(site.directory.resolve("before.json"))).contains("\"Limits\"");
    }

    @Test
    void reads() {
        assertThat(ok("read", d, "Counter", "Program:Main.Level", "identity/1/1", "identity/1"))
                .contains("\"value\": 7").contains("\"type\": \"DINT\"").contains("0100");
        assertThat(ok("read", d, "Arr", "--count", "4")).contains("\"type\": \"INT\"");
        CliRun partial = site.run("read", d, "Counter", "Missing");
        assertThat(partial.code()).isEqualTo(6);
        assertThat(partial.out()).contains("CIP general status");
        assertThat(site.run("read", d, "Missing").code()).isEqualTo(4);
        assertThat(site.run("read", d, "N7:0").code()).isEqualTo(2);
        assertThat(site.run("--originator", "1:2", "read", d, "N7:0").code()).isEqualTo(4);
        assertThat(site.run("read", d, "a b").code()).isEqualTo(2);
        assertThat(site.run("pccc", "read", d, "Counter").code()).isEqualTo(2);
        assertThat(site.run("pccc", "write", d, "Counter", "1").code()).isEqualTo(2);
        assertThat(site.run("--originator", "1:2", "pccc", "read", d, "N7:0").code()).isEqualTo(4);
        assertThat(site.run("pccc").code()).isEqualTo(2);
        assertThat(ok("attr", "get", d, "identity/1/6")).contains("63000000");
        assertThat(ok("attr", "list", d, "identity/1")).contains("\"hex\"");
        assertThat(site.run("attr", "get", d, "identity/1").code()).isEqualTo(2);
        assertThat(site.run("attr", "list", d, "identity/1/1").code()).isEqualTo(2);
        assertThat(ok("service", d, "0x0E", "identity/1/1")).contains("0100");
        assertThat(ok("assembly", "get", d, "100")).contains("00000000");
        assertThat(ok("watch", d, "Counter", "--poll", "100ms", "--count", "2")).contains("Counter  7");
        assertThat(ok("watch", d, "Counter", "--count", "1", "--output", "jsonl")).contains("ethip-cli/watch/1");
        assertThat(ok("watch", d, "Counter", "--duration", "150ms", "--poll", "100ms", "--output", "csv"))
                .startsWith("time,name,value,error");
        assertThat(site.run("watch", d, "Missing", "--count", "1").code()).isEqualTo(4);
        assertThat(site.run("watch", d, "Counter", "--poll", "1ms").code()).isEqualTo(2);
    }

    @Test
    void tagsAndTemplates() throws IOException {
        assertThat(ok("programs", d)).contains("Main");
        assertThat(ok("tags", "list", d)).contains("Program:Main.Level").contains("STRUCT");
        ok("tags", "export", d, "--file", "tags.csv");
        ok("tags", "export", d, "--file", "tags.json");
        assertThat(ok("tags", "check", "tags.csv")).contains("\"problems\": []");
        assertThat(ok("tags", "diff", "tags.csv", "tags.json")).contains("\"changes\": []");
        Files.writeString(directory.resolve("old.csv"), "name,type,count\nCounter,INT,1\nGone,DINT,1\n");
        assertThat(ok("tags", "diff", "old.csv", d, "--live")).contains("changed").contains("removed")
                .contains("added");
        Files.writeString(directory.resolve("bad.csv"), "a b,DINT\nx,NOPE\ny,DINT,z\nonly\nz,DINT\nZ,DINT\n");
        CliRun check = site.run("tags", "check", "bad.csv");
        assertThat(check.code()).isEqualTo(6);
        assertThat(check.out()).contains("line 1").contains("line 2").contains("line 3").contains("line 4")
                .contains("already in the list");
        assertThat(ok("template", d, "Text")).contains("LEN").contains("DATA");
        assertThat(ok("template", d, "0xFCE", "--output", "table")).contains("STRING");
        assertThat(site.run("template", d, "Counter").code()).isEqualTo(2);
        assertThat(site.run("tags").code()).isEqualTo(2);
        assertThat(site.run("tags", "check", "absent.csv").code()).isEqualTo(2);
    }

    @Test
    void aChangeNeedsAConfirmation() throws IOException {
        CliRun refused = site.run("write", d, "Counter", "5");
        assertThat(refused.code()).isEqualTo(5);
        assertThat(refused.err()).contains("Nothing was sent");
        site.answer = Optional.of(false);
        assertThat(site.run("write", d, "Counter", "5").code()).isEqualTo(5);
        assertThat(site.integer("Counter")).isEqualTo(7);
        CliRun dry = site.run("--dry-run", "write", d, "Counter", "5");
        assertThat(dry.code()).isZero();
        assertThat(dry.err()).contains("dry run: would write Counter").contains("value before 7");
        assertThat(site.integer("Counter")).isEqualTo(7);
        assertThat(directory.resolve("state").resolve("audit.jsonl")).doesNotExist();
        site.answer = Optional.of(true);
        ok("write", d, "Counter", "5");
        assertThat(site.integer("Counter")).isEqualTo(5);
        assertThat(site.questions).last().asString().contains("write Counter").contains("Send?");
        assertThat(Files.readString(directory.resolve("state").resolve("audit.jsonl")))
                .contains("\"target\":\"Counter\",\"before\":7,\"sent\":5,\"result\":\"ok\"");
    }

    @Test
    void theReadOnlyLockRefusesEveryChange() {
        for (String[] change : new String[][] {{"write", d, "Counter", "1"}, {"reset", d},
                {"attr", "set", d, "identity/1/1", "--hex", "00"}, {"assembly", "set", d, "100", "00000000"},
                {"service", d, "0x05", "identity/1"}}) {
            String[] args = new String[change.length + 2];
            args[0] = "--read-only";
            args[1] = "--yes";
            System.arraycopy(change, 0, args, 2, change.length);
            CliRun r = site.run(args);
            assertThat(r.code()).as(String.join(" ", args)).isEqualTo(5);
        }
        assertThat(site.integer("Counter")).isEqualTo(7);
        assertThat(site.resets).hasValue(0);
    }

    @Test
    void changes() {
        ok("--yes", "write", d, "Arr", "1", "2", "3", "4");
        ok("--yes", "write", d, "Speed", "1.5", "--type", "REAL");
        ok("--yes", "write", d, "Run", "on");
        assertThat(ok("read", d, "Speed", "Run")).contains("1.5").contains("true");
        assertThat(site.run("--yes", "write", d, "Counter", "x").code()).isEqualTo(2);
        assertThat(site.run("--yes", "write", d, "identity/1/1", "1").code()).isEqualTo(2);
        assertThat(site.run("--yes", "write", d, "Missing", "1").code()).isEqualTo(4);
        assertThat(site.run("--yes", "write", d, "Missing", "1", "--type", "DINT").code()).isEqualTo(4);
        assertThat(site.run("--yes", "write", d, "Text", "1").code()).isEqualTo(2);
        ok("--yes", "assembly", "set", d, "100", "01020304");
        assertThat(ok("assembly", "get", d, "100")).contains("01020304");
        assertThat(site.run("--yes", "attr", "set", d, "identity/1/1", "7", "--type", "UINT").code()).isEqualTo(4);
        assertThat(site.run("--yes", "attr", "set", d, "identity/1/1").code()).isEqualTo(2);
        assertThat(ok("--dry-run", "attr", "set", d, "identity/1/1", "--hex", "0700")).contains("\"sent\": false");
        assertThat(ok("--dry-run", "service", d, "0x05", "identity/1")).contains("\"sent\": false");
        assertThat(ok("--yes", "service", d, "0x05", "identity/1", "--data", "00")).contains("\"status\": 0");
        assertThat(ok("--yes", "reset", d, "--type", "0")).contains("\"sent\": true");
        assertThat(site.resets).hasValue(2);
        assertThat(site.run("reset", d, "--type", "9").code()).isEqualTo(2);
        assertThat(site.run("service", d, "999", "identity/1").code()).isEqualTo(2);
    }

    @Test
    void siteProfiles() {
        ok("site", "add", "lab", "--device", "plc=" + d, "--broadcast", d, "--originator", "1:2");
        assertThat(ok("site", "list")).contains("lab");
        assertThat(ok("--site", "lab", "read", "plc", "Counter")).contains("7");
        ok("site", "use", "lab");
        assertThat(ok("read", "plc", "Counter")).contains("7");
        assertThat(ok("site", "show")).contains("\"originator\": \"1:2\"");
        assertThat(ok("__complete", "devices", "--output", "table")).contains("plc");
        assertThat(ok("__complete", "sites")).contains("lab");
        ok("site", "add", "locked", "--read-only", "--device", "plc=" + d);
        assertThat(site.run("--site", "locked", "--yes", "write", "plc", "Counter", "1").code()).isEqualTo(5);
        ok("site", "remove", "lab");
        assertThat(site.run("site", "remove", "lab").code()).isEqualTo(2);
        assertThat(site.run("site", "show").code()).isEqualTo(2);
        assertThat(site.run("site", "show", "../x").code()).isEqualTo(2);
        assertThat(site.run("--originator", "no", "read", d, "N7:0").code()).isEqualTo(2);
    }

    @Test
    void theSimulatorNeedsAnOriginatorAndAGoodList() throws IOException {
        Files.writeString(directory.resolve("sim.csv"), "name,type,count\nA,DINT,\nB,INT,3\nS,STRUCT,\n");
        assertThat(site.run("sim", "--tags", "sim.csv", "--bind", "127.0.0.1:44899").code()).isEqualTo(2);
        CliRun r = site.run("--originator", "1:2", "sim", "--tags", "sim.csv", "--bind", "127.0.0.1:44899",
                "--duration", "100ms");
        assertThat(r.code()).as(r.err()).isZero();
        assertThat(r.out()).contains("with 2 tags");
        Files.writeString(directory.resolve("bad.csv"), "A,NOPE\n");
        assertThat(site.run("--originator", "1:2", "sim", "--tags", "bad.csv", "--bind", "127.0.0.1:44899").code())
                .isEqualTo(2);
        assertThat(site.run("--originator", "1:2", "sim", "--tags", "sim.csv", "--bind", d).code()).isEqualTo(2);
    }

    @Test
    void skillsAndCompletion() {
        assertThat(ok("skills", "list", "--output", "table")).contains("ethip-cli").contains("ethip-troubleshoot");
        assertThat(ok("skills", "show", "ethip-cli")).contains("name: ethip-cli").doesNotContain("@ethip-cli-version@");
        ok("skills", "install", "--dir", "sk");
        assertThat(directory.resolve("sk/ethip-cli/SKILL.md")).exists();
        ok("skills", "update", "--dir", "sk");
        assertThat(ok("skills", "list")).contains("\"installed\"");
        ok("skills", "remove", "--dir", "sk");
        assertThat(directory.resolve("sk/ethip-cli/SKILL.md")).doesNotExist();
        for (String shell : new String[] {"bash", "zsh", "fish", "powershell"}) {
            assertThat(ok("completion", shell)).contains("ethip").contains("discover");
        }
        assertThat(site.run("completion", "tcsh").code()).isEqualTo(2);
    }
}
