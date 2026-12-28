package com.monindo.protocol.ethip.cli.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.resolve.SharedAddresses;
import com.monindo.protocol.ethip.cli.serve.ServeConfig;
import com.monindo.protocol.ethip.cli.serve.ServeConfigReader;
import com.monindo.protocol.ethip.kb.Kb;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The static part of the container image: its recipe, and the configuration files of its test and of the guide. */
class ContainerTest {

    private static final String LABEL = "org.opencontainers.image.";

    @TempDir
    Path dir;

    private static String text(String file) throws IOException {
        return Files.readString(Kb.basedir().resolve(file), StandardCharsets.UTF_8);
    }

    /** The instructions of the Dockerfile, each on one line, without comments. */
    private static List<String> instructions() throws IOException {
        return text("container/Dockerfile").replaceAll("(?m)^#.*\n", "").replaceAll("\\\\\n\\s*", "").lines()
                .filter(l -> !l.isBlank()).toList();
    }

    private static List<String> all(String instruction) throws IOException {
        return instructions().stream().filter(l -> l.startsWith(instruction + " "))
                .map(l -> l.substring(instruction.length() + 1)).toList();
    }

    @Test
    void theBaseImageIsPinnedAndTheBuildDownloadsNothingElse() throws IOException {
        assertThat(all("FROM")).singleElement().asString()
                .matches("eclipse-temurin:21-jre-jammy@sha256:[0-9a-f]{64}");
        // The first one is the launcher, written in the Dockerfile itself.
        assertThat(all("COPY")).containsExactly("--chmod=0755 <<'EOF' /usr/local/bin/ethip",
                "--chmod=0644 ethip.jar /opt/ethip/ethip.jar");
        assertThat(all("ADD")).isEmpty();
        // A "# syntax=" line downloads a builder.
        assertThat(text("container/Dockerfile")).doesNotContain("apt-get", "curl", "wget", "syntax=");
    }

    @Test
    void theImageKeepsItsInterface() throws IOException {
        assertThat(all("USER")).containsExactly("10001:10001");
        assertThat(all("ENTRYPOINT")).containsExactly("[\"ethip\"]");
        assertThat(all("CMD")).containsExactly("[\"serve\", \"/etc/ethip/serve.yaml\"]");
        assertThat(all("EXPOSE")).containsExactly("44818/tcp 44818/udp");
        assertThat(all("ENV")).containsExactly("ETHIP_CONFIG_DIR=/etc/ethip ETHIP_STATE_DIR=/var/lib/ethip");
        assertThat(all("ARG")).containsExactly("VERSION=dev", "REVISION=unknown", "CREATED=1970-01-01T00:00:00Z");
        assertThat(all("HEALTHCHECK")).isEmpty();
        assertThat(all("RUN")).singleElement().asString().contains("useradd --system --uid 10001");
        assertThat(instructions()).contains("exec java -jar /opt/ethip/ethip.jar \"$@\"");
    }

    @Test
    void theLabelsAreComplete() throws IOException {
        assertThat(all("LABEL")).singleElement().asString().isEqualTo(String.join(" ",
                LABEL + "title=\"ethip-cli\"",
                LABEL + "description=\"Find, read, write and simulate EtherNet/IP devices\"",
                LABEL + "vendor=\"Monindo\"",
                LABEL + "licenses=\"AGPL-3.0-only\"",
                LABEL + "source=\"https://github.com/monindo/ethip-cli\"",
                LABEL + "version=\"$VERSION\"",
                LABEL + "revision=\"$REVISION\"",
                LABEL + "created=\"$CREATED\"",
                LABEL + "base.name=\"docker.io/library/eclipse-temurin:21-jre-jammy\""));
    }

    @Test
    void theFilesOfTheSmokeTestAcceptNoWriter() throws IOException {
        for (String file : List.of("serve.yaml", "reload.yaml")) {
            ServeConfig c = ServeConfigReader.read(Kb.basedir().resolve("container/smoke").resolve(file),
                    SharedAddresses.NONE);
            assertThat(c.allowFrom()).as(file).isEmpty();
            assertThat(c.items()).as(file).anyMatch(ServeConfig.Item::writable);
        }
    }

    @Test
    void theExampleOfTheGuideIsAValidFile() throws IOException {
        String guide = text("docs/how-to/run-serve-as-a-service.md");
        int start = guide.indexOf("```yaml\n", guide.indexOf("## Run it in a container")) + "```yaml\n".length();
        Path file = dir.resolve("serve.yaml");
        Files.writeString(file, guide.substring(start, guide.indexOf("```", start)), StandardCharsets.UTF_8);
        ServeConfig c = ServeConfigReader.read(file, SharedAddresses.NONE);
        assertThat(c.bind().getAddress().isAnyLocalAddress()).isTrue();
        assertThat(c.stateDir().map(Path::toString)).contains("/var/lib/ethip");
        assertThat(c.allowFrom()).isEmpty();
        assertThat(guide).contains("--read-only --tmpfs /tmp --cap-drop ALL --security-opt no-new-privileges");
    }
}
