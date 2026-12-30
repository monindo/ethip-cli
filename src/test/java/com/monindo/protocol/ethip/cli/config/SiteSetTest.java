package com.monindo.protocol.ethip.cli.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.TestSite;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code site set}, {@code site use --none}, the description of a profile and the empty {@code --site}. */
class SiteSetTest {

    private static final String FILE = """
            # The bakery, line 1 \u2014 \uD83C\uDF5E
            broadcast: 192.0.2.255   # the machine network
            originator: "1234:1"

            # ask Ana before a change
            devices:
              plc: 192.0.2.10/1,0  # the main controller
              # out of order since May
              drive: "192.0.2.11"
            mcp:
              writable:
                - "plc Setpoint"   # agreed
            """;

    @TempDir
    private Path dir;
    private TestSite site;
    private Path file;

    @BeforeEach
    void start() throws IOException {
        site = new TestSite(dir);
        file = dir.resolve("config/sites/plant.yaml");
        SecureFiles.write(file, FILE);
    }

    @AfterEach
    void stop() {
        site.close();
    }

    private CliRun set(String... args) {
        List<String> all = new ArrayList<>(List.of("site", "set", "plant"));
        all.addAll(List.of(args));
        return site.run(all.toArray(String[]::new));
    }

    @Test
    void theRestOfTheFileStays() throws IOException {
        assertThat(set("--broadcast", "198.51.100.255").code()).isZero();
        assertThat(file).content().isEqualTo(FILE.replace("192.0.2.255 ", "\"198.51.100.255\" "));
        assertThat(set("--device", "drive=192.0.2.12", "--device", "io=192.0.2.13").code()).isZero();
        assertThat(file).content().contains("drive: \"192.0.2.12\"\n  \"io\": \"192.0.2.13\"\nmcp:", "# out of order",
                "# agreed", "# the main controller");
        assertThat(set("--remove-device", "io", "--timeout", "2s", "--read-only", "--description", "Line 1: \"old\" \\")
                .code()).isZero();
        assertThat(file).content().doesNotContain("io\"").contains("# ask Ana", "timeout: \"2s\"", "read-only: true");
        assertThat(site.run("site", "show", "plant").out()).contains("Line 1: \\\"old\\\" \\\\", "plc Setpoint",
                "\"readOnly\": true");
        assertThat(set("--unset", "timeout", "--unset", "read-only", "--unset", "description", "--unset", "originator")
                .code()).isZero();
        assertThat(file).content().doesNotContain("timeout", "read-only", "description", "originator")
                .contains("# ask Ana", "# The bakery");
        assertThat(set("--remove-device", "plc", "--remove-device", "drive").code()).isZero();
        assertThat(file).content().contains("mcp:", "# agreed").doesNotContain("devices");
        assertThat(set("--device", "new=192.0.2.14").code()).isZero();
        assertThat(site.run("site", "show", "plant").out()).contains("\"new\": \"192.0.2.14\"", "plc Setpoint");
    }

    @Test
    void theLastDeviceCanBeReplacedByAnother() {
        assertThat(set("--remove-device", "drive", "--device", "z=192.0.2.9").code()).isZero();
        assertThat(file).content().contains("  \"z\": \"192.0.2.9\"\nmcp:").doesNotContain("drive");
    }

    @Test
    void anotherFormOfTheFileIsWrittenAgainAndSaid() throws IOException {
        for (String text : List.of("{broadcast: 192.0.2.255} # flow\n", "", "# only a comment\n", "broadcast:\n",
                "broadcast: 192.0.2.255", "devices: {plc: 192.0.2.1}\n", "\uFEFFtimeout: 1s\n",
                "devices:\r\n  plc: 192.0.2.1\r\n")) {
            SecureFiles.write(file, text);
            CliRun r = set("--originator", "7:7", "--device", "a b=192.0.2.2");
            assertThat(r.code()).as(text).isZero();
            String shown = site.run("site", "show", "plant").out();
            assertThat(shown).as(text).contains("\"originator\": \"7:7\"", "\"a b\": \"192.0.2.2\"");
            assertThat(shown.contains("192.0.2.1\"")).as(text).isEqualTo(text.contains("plc"));
            if (text.startsWith("{")) {
                assertThat(r.err()).contains("comments");
            }
        }
    }

    @Test
    void wrongValuesChangeNothing() throws IOException {
        for (String[] wrong : List.of(new String[0], new String[] {"--unset", "devices"},
                new String[] {"--unset", "timeout", "--timeout", "1s"}, new String[] {"--remove-device", "none"},
                new String[] {"--device", "a=x:y:z/1"}, new String[] {"--description", "two\nlines"},
                new String[] {"--description", "x".repeat(201)}, new String[] {"--description", " "})) {
            assertThat(set(wrong).code()).as(String.join(" ", wrong)).isEqualTo(2);
        }
        assertThat(site.run("site", "set", "other", "--timeout", "1s").code()).isEqualTo(2);
        assertThat(Files.readString(file)).isEqualTo(FILE);
        assertThat(dir.resolve("config/sites/other.yaml")).doesNotExist();
    }

    @Test
    void noDefaultSiteAndAnEmptySite() throws IOException {
        site.run("site", "add", "locked", "--read-only", "--description", "A locked site");
        SecureFiles.write(dir.resolve("config/sites/bad.yaml"), "nonsense: [");
        assertThat(site.run("site", "use", "locked").code()).isZero();
        assertThat(site.onTerminal("site", "list").out()).contains("A locked site", "cannot be read");
        assertThat(site.run("--yes", "write", site.device(), "Counter", "5").code()).isEqualTo(5);
        assertThat(site.run("--site=", "--yes", "write", site.device(), "Counter", "5").code()).isZero();
        assertThat(site.run("site", "use").code()).isEqualTo(2);
        assertThat(site.run("site", "use", "locked", "--none").code()).isEqualTo(2);
        assertThat(site.run("site", "use", "--none").code()).isZero();
        assertThat(site.run("site", "use", "--none").code()).isZero();
        assertThat(site.run("site", "show").code()).isEqualTo(2);
    }

    @Test
    void twoProgramsThatChangeOneProfileLoseNothing() throws Exception {
        List<Thread> all = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String device = "d" + i + "=192.0.2.1";
            all.add(Thread.ofPlatform().start(() -> set("--device", device)));
        }
        for (Thread t : all) {
            t.join();
        }
        assertThat(site.run("site", "show", "plant").out()).contains("\"d0\"", "\"d3\"", "\"d7\"", "\"plc\"");
    }
}
