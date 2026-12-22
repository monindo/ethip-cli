package com.monindo.protocol.ethip.cli.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.docs.DocChecks;
import com.monindo.protocol.ethip.kb.Kb;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Documentation consistency of ethip-cli (see {@link DocChecks}, in the ethip-common test-jar). */
class DocsConsistencyTest {

    static final List<String> MANDATORY = List.of(
            "README.md", "AGENTS.md", "NOTICE", "LICENSE", "CHANGELOG.md", "CONTRIBUTING.md", "SECURITY.md",
            "docs/README.md", "docs/reference/commands.md", "internal/README.md", "internal/maintenance/DESIGN.md",
            "internal/ethip/knowledge-base-consumption.md", "internal/ethip/feature-matrix.md",
            "internal/ethip/building.md", "internal/security/SECURITY_DESIGN_DECISIONS.md",
            "internal/security/THREAT_MODEL.md", "internal/security/ATTACK_SURFACE.md",
            "internal/security/SECURITY_TEST_RESULTS.md");

    @Test
    void mandatoryDocumentsExistAndAreIndexed() throws IOException {
        DocChecks.mandatoryDocumentsExistAndAreIndexed(MANDATORY);
    }

    @Test
    void linksAndPathsResolve() throws IOException {
        DocChecks.linksAndPathsResolve();
    }

    @Test
    void publicDocumentsStayPublic() throws IOException {
        DocChecks.publicDocumentsStayPublic();
    }

    /**
     * Until the first release, CHANGELOG.md may have no version section; then the shared check applies, which stops a
     * release whose version has no section.
     */
    @Test
    void changelogIsCurrent() throws IOException {
        String changelog = Files.readString(Kb.basedir().resolve("CHANGELOG.md"), StandardCharsets.UTF_8);
        String pom = Files.readString(Kb.basedir().resolve("pom.xml"), StandardCharsets.UTF_8);
        boolean unreleased = !changelog.contains("\n## ") && pom.contains("-SNAPSHOT</version>");
        if (!unreleased) {
            DocChecks.changelogIsCurrent();
        }
        assertThat(changelog).startsWith("# Changelog\n");
    }

    @Test
    void agentsCommandsMatchTheBuild() throws IOException {
        DocChecks.agentsCommandsMatchTheBuild(List.of("`mvn -B verify`", "`mvn -B verify -Psecurity-scan`",
                "-Dtest=DescribeDriftTest -Dethip.regen=true", "-Dethip.cli.command="),
                List.of("src/test/java/com/monindo/protocol/ethip/cli/BinaryTest.java"));
    }
}
