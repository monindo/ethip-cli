package com.monindo.protocol.ethip.cli.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Host;
import com.monindo.protocol.ethip.cli.safety.AuditTrail;
import com.monindo.protocol.ethip.cli.safety.Confirmer;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Durations, directories, files, profiles, the audit trail and the confirmation. */
class ConfigTest {

    @TempDir
    private Path dir;

    private Host host(Map<String, String> env, String os) {
        return new Host(env, dir.resolve("home"), os, q -> Optional.empty(), Clock.systemUTC(), dir);
    }

    @Test
    void durations() {
        assertThat(Durations.parse("500ms")).contains(Duration.ofMillis(500));
        assertThat(Durations.parse("3")).contains(Duration.ofSeconds(3));
        assertThat(Durations.parse("2m")).contains(Duration.ofMinutes(2));
        assertThat(Durations.parse("1h")).contains(Duration.ofHours(1));
        assertThat(Durations.parse("30d")).contains(Duration.ofDays(30));
        assertThat(Durations.parse("1.5s")).isEmpty();
        assertThat(Durations.parse("-1s")).isEmpty();
        assertThat(Durations.parse("1234567890s")).isEmpty();
        assertThat(Durations.parse("")).isEmpty();
        assertThat(Durations.format(Duration.ofMillis(1500))).isEqualTo("1500ms");
        assertThat(Durations.format(Duration.ofSeconds(90))).isEqualTo("90s");
        assertThat(Durations.format(Duration.ofMinutes(2))).isEqualTo("2m");
        assertThat(Durations.format(Duration.ofHours(3))).isEqualTo("3h");
        assertThat(Durations.format(Duration.ofDays(2))).isEqualTo("2d");
        assertThat(Durations.within(Duration.ofSeconds(1), Duration.ZERO, Duration.ofSeconds(1))).isTrue();
        assertThat(Durations.within(Duration.ofSeconds(2), Duration.ZERO, Duration.ofSeconds(1))).isFalse();
    }

    @Test
    void directoriesFollowTheOperatingSystem() {
        Path home = dir.resolve("home");
        Dirs linux = Dirs.of(host(Map.of(), "Linux"));
        assertThat(linux.config()).isEqualTo(home.resolve(".config/ethip"));
        assertThat(linux.state()).isEqualTo(home.resolve(".local/state/ethip"));
        assertThat(Dirs.of(host(Map.of(), "Mac OS X")).config())
                .isEqualTo(home.resolve("Library/Application Support/ethip"));
        assertThat(Dirs.of(host(Map.of(), "Windows 11")).config())
                .isEqualTo(home.resolve("AppData/Roaming/ethip"));
        assertThat(Dirs.of(host(Map.of("ETHIP_CONFIG_DIR", "/c"), "Linux")).sites()).isEqualTo(Path.of("/c/sites"));
    }

    @Test
    void secureFilesAreOnlyForTheUser() throws IOException {
        Path f = dir.resolve("a/b/file.txt");
        SecureFiles.write(f, "hello");
        assertThat(SecureFiles.read(f, 100)).isEqualTo("hello");
        SecureFiles.write(f, "again");
        assertThat(SecureFiles.read(f, 100)).isEqualTo("again");
        assertThatThrownBy(() -> SecureFiles.read(f, 2)).isInstanceOf(IOException.class)
                .satisfies(e -> assertThat(SecureFiles.reason((IOException) e)).isNotBlank());
        assertThatThrownBy(() -> SecureFiles.read(dir.resolve("none"), 2)).isInstanceOf(NoSuchFileException.class)
                .satisfies(e -> assertThat(SecureFiles.reason((IOException) e)).isNotBlank());
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(f))).isEqualTo("rw-------");
        }
    }

    @Test
    void profiles() throws IOException {
        Profiles profiles = new Profiles(Dirs.of(host(Map.of(), "Linux")));
        assertThat(profiles.names()).isEmpty();
        assertThat(profiles.defaultName()).isEmpty();
        assertThatThrownBy(() -> profiles.load("plant")).isInstanceOf(CliException.class);
        assertThatThrownBy(() -> profiles.file("../x")).isInstanceOf(CliException.class);
        SecureFiles.write(profiles.file("plant"),
                "read-only: true\ndevices:\n  plc: 192.0.2.1\nmcp:\n  writable: [plc/A]\n");
        assertThat(profiles.load("plant").writable()).containsExactly("plc/A");
        assertThat(profiles.load("plant").readOnly()).isTrue();
        SecureFiles.write(profiles.file("bad"), "colour: red\n");
        assertThatThrownBy(() -> profiles.load("bad")).isInstanceOf(CliException.class)
                .hasMessageContaining("colour");
        profiles.use("plant");
        assertThat(profiles.defaultName()).contains("plant");
        assertThat(profiles.delete("plant")).isTrue();
        assertThat(profiles.defaultName()).isEmpty();
        assertThat(profiles.delete("plant")).isFalse();
    }

    @Test
    void theAuditTrailTurnsAtItsLimit() throws Exception {
        AuditTrail audit = new AuditTrail(dir, "session-1", Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        audit.open();
        audit.open();
        String big = "x".repeat(1 << 20);
        for (int i = 0; i < 12 * (Limits.AUDIT_FILES + 1); i++) {
            audit.record(Map.of("command", "write", "padding", big));
        }
        assertThat(dir.resolve("audit." + Limits.AUDIT_FILES + ".jsonl")).exists();
        assertThat(dir.resolve("audit." + (Limits.AUDIT_FILES + 1) + ".jsonl")).doesNotExist();
        assertThat(Files.size(audit.file())).isLessThanOrEqualTo(Limits.AUDIT_BYTES);
    }

    @Test
    void anAuditTrailThatCannotBeWrittenStopsTheCommand() throws Exception {
        Files.writeString(dir.resolve("file"), "x");
        AuditTrail audit = new AuditTrail(dir.resolve("file"), "s", Clock.systemUTC());
        assertThatThrownBy(audit::open).hasMessageContaining("nothing was sent");
    }

    @Test
    void theConfirmationTakesYesOnly() {
        assertThat(Confirmer.yes("yes")).isTrue();
        assertThat(Confirmer.yes(" Y ")).isTrue();
        assertThat(Confirmer.yes("no")).isFalse();
        assertThat(Confirmer.yes("")).isFalse();
        assertThat(Confirmer.yes(null)).isFalse();
    }
}
