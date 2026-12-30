package com.monindo.protocol.ethip.cli.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monindo.protocol.ethip.cli.json.JsonReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The file of what the page remembers. */
class UiMemoryTest {

    @TempDir
    private Path dir;

    private UiMemory memory() {
        return new UiMemory(dir, Clock.systemUTC());
    }

    private Path file() {
        return dir.resolve("ui.json");
    }

    @Test
    void itIsPrivateAndHasItsFieldsOnly() throws Exception {
        UiMemory m = memory();
        assertThat(m.content()).isEqualTo(UiMemory.Content.EMPTY);
        assertThat(file()).doesNotExist();
        m.set("theme", "dark");
        m.visit("plant", "line1", "device/tags");
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file()))).isEqualTo("rw-------");
        assertThat(JsonReader.readObject(Files.readString(file())).keySet()).containsExactly("schema", "theme",
                "help", "live", "lastSite", "recent");
        // A field of another program or of a person does not come back into the file.
        Files.writeString(file(), Files.readString(file()).replace("\"theme\"", "\"password\": \"secret\", \"theme\""));
        UiMemory next = memory();
        next.set("help", true);
        assertThat(file()).content().contains("line1", "dark").doesNotContain("secret");
        for (String key : List.of("password", "schema", "recent", "")) {
            assertThatThrownBy(() -> next.set(key, "x")).isInstanceOf(IllegalArgumentException.class);
        }
        for (String[] wrong : new String[][] {{"../x", null, "site"}, {"a", "b\nc", "site"},
            {"a", "x".repeat(257), "site"}, {"a", null, "device/Tag Name"}, {"a", null, "a/b/c"}}) {
            assertThatThrownBy(() -> next.visit(wrong[0], wrong[1], wrong[2]))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void aFileThatIsNotValidCountsAsEmptyAndIsSaid() throws IOException {
        for (String text : List.of("", "{", "[]", "{\"schema\":\"other/1\"}", "x".repeat((1 << 20) + 1),
                "{\"schema\":\"ethip-ui-memory/1\",\"recent\":5}")) {
            Files.writeString(file(), text);
            UiMemory m = memory();
            assertThat(m.content()).isEqualTo(UiMemory.Content.EMPTY);
            assertThat(m.problem()).isNotBlank();
            m.set("theme", "light");
            assertThat(memory().content().theme()).isEqualTo("light");
            assertThat(memory().problem()).isNull();
        }
        Files.writeString(file(), "{\"schema\":\"ethip-ui-memory/1\",\"theme\":\"<b>\",\"live\":\"1h\",\"lastSite\":"
                + "\"../a\",\"recent\":[{\"site\":\"../a\",\"time\":\"2026-01-01T00:00:00Z\"},5,{\"site\":\"ok\","
                + "\"time\":\"2026-01-01T00:00:00Z\"},{\"site\":\"b\",\"time\":\"soon\"}]}");
        assertThat(memory().content()).satisfies(c -> {
            assertThat(c.theme()).isNull();
            assertThat(c.live()).isNull();
            assertThat(c.lastSite()).isNull();
            assertThat(c.recent()).extracting(UiMemory.Recent::site).containsExactly("ok");
        });
    }

    @Test
    void theLastOnesComeFirstAndForgetEmptiesThem() {
        UiMemory m = memory();
        m.visit(null, null, "site");
        assertThat(file()).doesNotExist();
        for (int i = 0; i < 12; i++) {
            m.visit("s" + i, null, "site/devices");
        }
        m.visit(null, "192.0.2.1", "device/tags");
        m.visit("s9", "plc", "device/io");
        assertThat(m.content().recent()).hasSize(8);
        assertThat(m.content().recent().getFirst()).satisfies(r -> assertThat(r.place()).isEqualTo("device/io"));
        assertThat(m.content().lastSite()).isEqualTo("s9");
        // Another page of the same person wrote in the meantime.
        memory().set("live", "10s");
        m.set("theme", "dark");
        assertThat(memory().content().live()).isEqualTo("10s");
        m.forget();
        assertThat(memory().content().recent()).isEmpty();
        m.visit("s9", "plc", "device/tags");
        assertThat(memory().content().recent()).as("the open site does not come back by itself").isEmpty();
        m.visit("s1", null, "site");
        assertThat(memory().content().recent()).hasSize(1);
        assertThat(memory().content().theme()).isEqualTo("dark");
    }

    @Test
    void aDirectoryThatCannotBeWrittenIsSaid() throws IOException {
        Files.writeString(dir.resolve("file"), "x");
        UiMemory m = new UiMemory(dir.resolve("file"), Clock.systemUTC());
        m.set("theme", "dark");
        assertThat(m.problem()).contains("cannot be written");
    }
}
