package com.monindo.protocol.ethip.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.BuildInfo;
import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.TestSite;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import com.monindo.protocol.ethip.cli.skills.SkillFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SkillsCommandTest {

    @TempDir
    Path dir;

    private Path project;

    @BeforeEach
    void makeAProject() throws Exception {
        project = Files.createDirectories(dir.resolve("project"));
        Files.createDirectories(project.resolve(".git"));
        Files.createDirectories(project.resolve("src"));
    }

    private TestSite site() throws Exception {
        return new TestSite(dir.resolve("site")).directory(project.resolve("src"));
    }

    private static Map<String, String> results(CliRun r) throws Exception {
        Map<String, String> out = new java.util.TreeMap<>();
        for (Object t : (List<?>) JsonReader.readObject(r.out()).get("targets")) {
            for (Object f : (List<?>) ((Map<?, ?>) t).get("files")) {
                Map<?, ?> m = (Map<?, ?>) f;
                out.put((String) m.get("path"), (String) m.get("result"));
            }
        }
        return out;
    }

    @Test
    void installUpdateAndRemoveKeepTheChangesOfTheUser() throws Exception {
        Path skills = project.resolve(".claude/skills");
        Path skillMd = skills.resolve("ethip-cli/SKILL.md");
        try (TestSite site = site()) {
            CliRun r = site.run("skills", "install", "--agent", "claude");
            assertThat(r.code()).as(r.err()).isZero();
            assertThat(skillMd).isRegularFile();
            assertThat(skills.resolve(".ethip-skills.json")).isRegularFile();

            Files.writeString(skillMd, "my own text\n", StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.APPEND);
            r = site.run("skills", "update");
            assertThat(r.code()).isEqualTo(6);
            assertThat(r.err()).contains("--force");
            assertThat(results(r)).containsEntry("ethip-cli/SKILL.md", "kept-changed")
                    .containsEntry("ethip-cli/references/names.md", "unchanged");
            assertThat(Files.readString(skillMd)).endsWith("my own text\n");
            assertThat(site.run("skills", "update").code()).as("still changed").isEqualTo(6);

            r = site.run("skills", "remove");
            assertThat(r.code()).isEqualTo(6);
            assertThat(results(r)).containsEntry("ethip-cli/SKILL.md", "kept-changed")
                    .containsEntry("ethip-cli/references/names.md", "removed");
            assertThat(skillMd).isRegularFile();
            assertThat(skills.resolve("ethip-cli/references")).doesNotExist();
            assertThat(skills.resolve("ethip-troubleshoot")).doesNotExist();
            assertThat(Files.readString(skills.resolve(".ethip-skills.json"))).contains("ethip-cli/SKILL.md")
                    .doesNotContain("names.md");

            r = site.run("skills", "remove", "--force");
            assertThat(r.code()).isZero();
            assertThat(skills.resolve("ethip-cli")).doesNotExist();
            assertThat(skills.resolve(".ethip-skills.json")).doesNotExist();
            assertThat(site.run("skills", "remove").code()).isEqualTo(2);
            assertThat(site.run("skills", "update", "--agent", "claude").code()).isEqualTo(2);
        }
    }

    @Test
    void updateReplacesWhatTheUserDidNotChangeAndRemovesOldFiles() throws Exception {
        Path skills = project.resolve(".agents/skills");
        try (TestSite site = site()) {
            assertThat(site.run("skills", "install", "--agent", "generic", "ethip-cli").code()).isZero();
            assertThat(skills.resolve("ethip-troubleshoot")).doesNotExist();
            Path old = skills.resolve("ethip-cli/references/old.md");
            Files.writeString(old, "old page\n");
            Path units = skills.resolve("ethip-cli/references/names.md");
            Files.writeString(units, "names of an old version\n");
            Path manifest = skills.resolve(".ethip-skills.json");
            String text = Files.readString(manifest);
            String unitsSum = SkillFile.sha256(Files.readAllBytes(units));
            text = text.replaceFirst("(\"path\": \"ethip-cli/references/names.md\",\\s*\"sha256\": \")[0-9a-f]{64}",
                    "$1" + unitsSum);
            text = text.replace("\"files\": [", "\"files\": [\n    {\"path\": \"ethip-cli/references/old.md\", "
                    + "\"sha256\": \"" + SkillFile.sha256(Files.readAllBytes(old)) + "\"},");
            Files.writeString(manifest, text);

            CliRun r = site.run("skills", "update", "--agent", "generic");
            assertThat(r.code()).as(r.err()).isZero();
            assertThat(results(r)).containsEntry("ethip-cli/references/names.md", "replaced")
                    .containsEntry("ethip-cli/references/old.md", "removed");
            assertThat(old).doesNotExist();
            assertThat(Files.readString(units)).contains("PCCC address");
            assertThat(skills.resolve("ethip-troubleshoot")).doesNotExist();
        }
    }

    @Test
    void autoFindsTheAgentsAndAsks() throws Exception {
        try (TestSite site = site()) {
            assertThat(site.run("skills", "install").code()).as("no agent found").isEqualTo(2);
            Files.createDirectories(project.resolve(".claude"));
            Files.createDirectories(project.resolve(".github"));
            CliRun r = site.run("skills", "install");
            assertThat(r.code()).as("no terminal").isEqualTo(2);
            assertThat(r.err()).contains("--agent claude", "--yes");

            site.questions.clear();
            site.answer = java.util.Optional.of(false);
            assertThat(site.onTerminal("skills", "install").code()).isEqualTo(5);
            assertThat(site.questions).hasSize(2);

            site.answer = java.util.Optional.of(true);
            r = site.onTerminal("skills", "install");
            assertThat(r.code()).as(r.err()).isZero();
            assertThat(r.out()).contains("claude, project: ", "generic, project: ", "written");
            assertThat(project.resolve(".claude/skills/ethip-cli/SKILL.md")).isRegularFile();
            assertThat(project.resolve(".agents/skills/ethip-cli/SKILL.md")).isRegularFile();

            r = site.run("skills", "list");
            Map<String, Object> list = JsonReader.readObject(r.out());
            assertThat((List<?>) list.get("installed")).hasSize(2);
            assertThat((List<?>) list.get("skills")).hasSize(6);
            assertThat(site.onTerminal("skills", "list").out()).contains("installed: claude, project",
                    "ethip-troubleshoot");
            assertThat(site.run("--yes", "skills", "remove").code()).isZero();
            assertThat(project.resolve(".agents/skills/ethip-cli")).doesNotExist();
        }
    }

    @Test
    void aDryRunWritesNothing() throws Exception {
        try (TestSite site = site()) {
            CliRun r = site.run("--dry-run", "skills", "install", "--agent", "claude");
            assertThat(r.code()).isZero();
            assertThat(JsonReader.readObject(r.out())).containsEntry("dryRun", true);
            assertThat(results(r)).containsEntry("ethip-cli/SKILL.md", "written");
            assertThat(project.resolve(".claude")).doesNotExist();
            assertThat(site.onTerminal("--dry-run", "skills", "install", "--agent", "claude").out())
                    .startsWith("dry run, nothing changed: claude, project: ");
            assertThat(site.run("skills", "install", "--agent", "claude").code()).isZero();
            assertThat(results(site.run("--dry-run", "skills", "remove"))).containsEntry("ethip-cli/SKILL.md",
                    "removed");
            assertThat(project.resolve(".claude/skills/ethip-cli/SKILL.md")).isRegularFile();
        }
    }

    @Test
    void theDirectoryScopeAndNamesAreChecked() throws Exception {
        try (TestSite site = site()) {
            CliRun r = site.run("skills", "install", "--dir", "custom");
            assertThat(r.code()).as(r.err()).isZero();
            assertThat(project.resolve("src/custom/ethip-cli/SKILL.md")).isRegularFile();
            assertThat(site.run("skills", "remove", "--dir", "custom").code()).isZero();
            r = site.run("skills", "install", "--scope", "user", "--agent", "generic");
            assertThat(r.code()).as(r.err()).isZero();
            assertThat(site.home().resolve(".agents/skills/ethip-troubleshoot/SKILL.md")).isRegularFile();
            assertThat(site.run("skills", "update", "--scope", "user").code()).isZero();
            for (String[] args : List.of(new String[] {"skills", "install", "--dir", "x", "--agent", "claude"},
                    new String[] {"skills", "install", "--scope", "other", "--agent", "claude"},
                    new String[] {"skills", "install", "--agent", "other"},
                    new String[] {"skills", "install", "ethip-other", "--agent", "claude"},
                    new String[] {"skills", "update"},
                    new String[] {"skills", "show", "ethip-other"},
                    new String[] {"skills", "show", "ethip-cli", "references/none.md"},
                    new String[] {"skills"})) {
                assertThat(site.run(args).code()).as(String.join(" ", args)).isEqualTo(2);
            }
            assertThat(site.run("skills", "show", "ethip-cli").out()).startsWith("---\nname: ethip-cli\n");
            assertThat(site.run("skills", "show", "ethip-cli", "references/names.md").out())
                    .contains("PCCC address");
        }
    }

    @Test
    void filesThatBacnetDidNotInstallAreKept() throws Exception {
        Path mine = Files.createDirectories(project.resolve(".claude/skills/ethip-cli")).resolve("SKILL.md");
        Files.writeString(mine, "---\nname: ethip-cli\ndescription: mine\n---\n");
        try (TestSite site = site()) {
            CliRun r = site.run("skills", "install", "--agent", "claude");
            assertThat(r.code()).isEqualTo(6);
            assertThat(results(r)).containsEntry("ethip-cli/SKILL.md", "kept-not-ours");
            assertThat(Files.readString(mine)).contains("description: mine");
            assertThat(Files.readString(project.resolve(".claude/skills/.ethip-skills.json")))
                    .doesNotContain("ethip-cli/SKILL.md");
            r = site.run("skills", "remove");
            assertThat(r.code()).isZero();
            assertThat(mine).isRegularFile();
            assertThat(site.run("skills", "install", "--agent", "claude", "--force").code()).isZero();
            assertThat(Files.readString(mine)).contains("name: ethip-cli", "license: MIT-0");
        }
    }

    @Test
    void anUnsafeManifestOrALinkIsRefused() throws Exception {
        Path skills = Files.createDirectories(project.resolve(".claude/skills"));
        try (TestSite site = site()) {
            for (String path : List.of("../../outside.txt", "/etc/passwd", "other/SKILL.md", "ethip-cli/../x",
                    "ethip-cli/.hidden", "ethip--x/SKILL.md")) {
                Files.writeString(skills.resolve(".ethip-skills.json"), "{\"schema\": \"ethip-cli/skills-manifest/1\","
                        + " \"version\": \"1\", \"files\": [{\"path\": \"" + path + "\", \"sha256\": \""
                        + "0".repeat(64) + "\"}]}");
                CliRun r = site.run("skills", "remove", "--agent", "claude");
                assertThat(r.code()).as(path).isEqualTo(2);
                assertThat(r.err()).contains("not a valid manifest");
            }
            for (String bad : List.of("{", "[]", "{\"schema\": \"other\"}",
                    "{\"schema\": \"ethip-cli/skills-manifest/1\", \"version\": \"a b\", \"files\": []}",
                    "{\"schema\": \"ethip-cli/skills-manifest/1\", \"version\": \"1\", \"files\": [{\"path\": "
                            + "\"ethip-cli/SKILL.md\", \"sha256\": \"xyz\"}]}")) {
                Files.writeString(skills.resolve(".ethip-skills.json"), bad);
                assertThat(site.run("skills", "update", "--agent", "claude").code()).as(bad).isEqualTo(2);
            }
            Files.delete(skills.resolve(".ethip-skills.json"));
            Path elsewhere = Files.createDirectories(dir.resolve("elsewhere"));
            try {
                Files.createSymbolicLink(skills.resolve("ethip-cli"), elsewhere);
            } catch (UnsupportedOperationException | java.io.IOException e) {
                Assumptions.abort("no symbolic links here");
            }
            CliRun r = site.run("skills", "install", "--agent", "claude");
            assertThat(r.code()).isEqualTo(2);
            assertThat(r.err()).contains("symbolic link");
            try (var s = Files.list(elsewhere)) {
                assertThat(s.count()).isZero();
            }
        }
    }
}
