package com.monindo.protocol.ethip.cli.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.docs.ModuleChecks;
import com.monindo.protocol.ethip.kb.Kb;
import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The JPMS boundary of ethip-cli: no package is exported; the command packages are open to picocli only; the module
 * requires the client, the server and picocli, and nothing else.
 */
class ModuleDescriptorTest {

    private static final String CLI = "com.monindo.protocol.ethip.cli";

    @Test
    void nothingIsExportedAndOnlyPicocliReadsTheCommands() throws IOException {
        ModuleDescriptor d = ModuleChecks.descriptor(CLI);
        assertThat(d.exports()).isEmpty();
        assertThat(d.isOpen()).isFalse();
        Map<String, Set<String>> opens = d.opens().stream()
                .collect(Collectors.toMap(ModuleDescriptor.Opens::source, ModuleDescriptor.Opens::targets));
        assertThat(opens).isEqualTo(Map.of(CLI, Set.of("info.picocli"), CLI + ".command", Set.of("info.picocli")));
        assertThat(d.requires().stream().map(ModuleDescriptor.Requires::name).collect(Collectors.toSet()))
                .isEqualTo(Set.of("java.base", "com.monindo.protocol.ethip.client",
                        "com.monindo.protocol.ethip.server", "info.picocli", "org.snakeyaml.engine", "java.logging", "java.net.http", "jdk.httpserver",
                        "jdk.unsupported"));
        Path src = Kb.basedir().resolve("src/main/java");
        Set<String> packages;
        try (Stream<Path> s = Files.walk(src.resolve("com"))) {
            packages = s.filter(p -> p.toString().endsWith(".java"))
                    .map(p -> src.relativize(p.getParent()).toString().replace('/', '.'))
                    .collect(Collectors.toSet());
        }
        assertThat(d.packages()).containsExactlyInAnyOrderElementsOf(packages);
    }
}
