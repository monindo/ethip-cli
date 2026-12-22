package com.monindo.protocol.ethip.cli.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.kb.Kb;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The command reference in docs/ is the output of {@code ethip describe --output md}. Write them again with
 * {@code mvn -B test -Dtest=DescribeDriftTest -Dethip.regen=true}.
 */
class DescribeDriftTest {

    @Test
    void theReferencePageIsCurrent() throws IOException {
        CliRun r = CliRun.of("describe", "--output", "md");
        assertThat(r.code()).as(r.err()).isZero();
        String text = r.out().replace(System.lineSeparator(), "\n");
        Path file = Kb.basedir().resolve("docs/reference/commands.md");
        if (Boolean.getBoolean("ethip.regen")) {
            Files.writeString(file, text, StandardCharsets.UTF_8);
        }
        assertThat(Files.readString(file, StandardCharsets.UTF_8))
                .as("docs/reference/commands.md is not the output of 'ethip describe --output md': run mvn -B test -Dtest=DescribeDriftTest -Dethip.regen=true")
                .isEqualTo(text);
    }
}
