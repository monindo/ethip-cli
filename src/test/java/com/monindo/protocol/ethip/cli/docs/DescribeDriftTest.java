package com.monindo.protocol.ethip.cli.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.kb.Kb;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The generated pages of docs/reference are the output of {@code ethip describe --output md}. Write them again with
 * {@code mvn -B test -Dtest=DescribeDriftTest -Dethip.regen=true}.
 */
class DescribeDriftTest {

    @ParameterizedTest
    @CsvSource({"commands, commands.md", "limits, limits.md"})
    void theReferencePagesAreCurrent(String page, String name) throws IOException {
        CliRun r = CliRun.of("describe", "--output", "md", "--page", page);
        assertThat(r.code()).as(r.err()).isZero();
        String text = r.out().replace(System.lineSeparator(), "\n");
        Path file = Kb.basedir().resolve("docs/reference").resolve(name);
        if (Boolean.getBoolean("ethip.regen")) {
            Files.writeString(file, text, StandardCharsets.UTF_8);
        }
        assertThat(Files.readString(file, StandardCharsets.UTF_8))
                .as("docs/reference/" + name + " is not current: run mvn -B test -Dtest=DescribeDriftTest "
                        + "-Dethip.regen=true")
                .isEqualTo(text);
    }

    @Test
    void theDescriptionIsJsonAndAWrongPageIsAUsageError() {
        assertThat(CliRun.of("describe").out()).contains("ethip-cli/describe/1", "\"limits\"");
        assertThat(CliRun.of("describe", "--output", "md", "--page", "other").code()).isEqualTo(2);
        assertThat(CliRun.of("describe", "--page", "limits").code()).isEqualTo(2);
    }
}
