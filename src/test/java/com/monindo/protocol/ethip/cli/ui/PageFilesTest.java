package com.monindo.protocol.ethip.cli.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.TestSite;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import com.monindo.protocol.ethip.cli.mcp.McpTools;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The files of the web page: third-party files, forbidden constructs, the brand, and what the page covers. */
class PageFilesTest {

    private static final Path DIR = Path.of(System.getProperty("ethip.basedir", "."),
            "src/main/resources/com/monindo/protocol/ethip/cli/ui");
    private static final JsonReader.Limits LIMITS = new JsonReader.Limits(16 << 20, 64, 1_000_000, 1 << 20);

    @TempDir
    private Path dir;

    private static String text(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    private static List<Path> own() throws IOException {
        try (Stream<Path> s = Files.list(DIR)) {
            return s.filter(Files::isRegularFile).sorted().toList();
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object o) {
        return o == null ? List.of() : (List<Map<String, Object>>) o;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return (Map<String, Object>) o;
    }

    @Test
    void theServerKnowsEveryScriptAndStyle() throws IOException {
        Set<String> found = new TreeSet<>();
        for (Path p : own()) {
            String n = p.getFileName().toString();
            if (n.endsWith(".js") || n.endsWith(".css")) {
                found.add(n);
            }
        }
        UiServer.FILES.stream().filter(f -> f.startsWith("third-party/")).forEach(found::add);
        assertThat(UiServer.FILES).containsExactlyInAnyOrderElementsOf(found);
    }

    @Test
    void theThirdPartyFilesAreTheOnesOfTheManifest() throws Exception {
        Map<String, Object> manifest = JsonReader.readObject(text(DIR.resolve("third-party/manifest.cdx.json")));
        Set<String> named = new TreeSet<>(Set.of("manifest.cdx.json"));
        String about = text(DIR.resolve("view-about.js"));
        for (Map<String, Object> c : list(manifest.get("components"))) {
            assertThat((String) c.get("purl")).startsWith("pkg:npm/").endsWith("@" + c.get("version"));
            assertThat(about).as("About names the version").contains(" " + c.get("version") + ", ");
            for (Map<String, Object> f : list(c.get("components"))) {
                byte[] content = Files.readAllBytes(DIR.resolve("third-party/" + f.get("name")));
                assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)))
                        .as("%s", f.get("name")).isEqualTo(list(f.get("hashes")).get(0).get("content"));
                named.add((String) f.get("name"));
            }
        }
        try (Stream<Path> s = Files.list(DIR.resolve("third-party"))) {
            assertThat(s.map(p -> p.getFileName().toString())).containsExactlyInAnyOrderElementsOf(named);
        }
    }

    @Test
    void noFileUsesAForbiddenConstruct() throws IOException {
        Pattern forbidden = Pattern.compile("innerHTML|outerHTML|insertAdjacentHTML|document\\.write|v-html|"
                + "javascript:|\\beval\\b|new Function|\\btemplate:|\\bstyle=\"|\\bon[a-z]+=\"|srcdoc|"
                + "createContextualFragment|DOMParser");
        Pattern address = Pattern.compile("https?://|//cdn|@import|url\\(");
        for (Path p : own()) {
            String t = text(p);
            assertThat(forbidden.matcher(t).results().map(m -> m.group()).toList()).as("%s", p).isEmpty();
            if (!p.endsWith("brand.json")) {
                assertThat(address.matcher(t.replace("http://www.w3.org/2000/svg", "")).find()).as("%s", p)
                        .isFalse();
            }
        }
        // The only scripts without a file of their own would need another policy.
        for (String f : List.of("index.html", "start.html", "error.html")) {
            assertThat(text(DIR.resolve(f))).doesNotContainPattern("<script(?![^>]*src=)");
        }
        assertThat(text(DIR.resolve("error.html"))).doesNotContain("src=", "href=");
    }

    @Test
    void theBrandIsInOneFile() throws Exception {
        for (Path p : own()) {
            if (!p.endsWith("brand.json")) {
                assertThat(text(p)).as("%s", p).doesNotContainIgnoringCase("monindo")
                        .doesNotContainPattern("#[0-9a-fA-F]{6}\\b|\\brgba?\\([0-9]");
            }
        }
        Map<String, Object> brand = JsonReader.readObject(text(DIR.resolve("brand.json")));
        assertThat(brand.keySet()).containsExactlyInAnyOrder("vendor", "tool", "protocol", "web", "copyright",
                "licence", "notice", "themes");
        assertThat(brand).containsEntry("vendor", "Monindo");
        // Each text colour is readable on each ground of its theme (WCAG 2.2 AA).
        for (String theme : List.of("light", "dark")) {
            Map<String, Object> c = map(map(brand.get("themes")).get(theme));
            assertThat(c.keySet()).containsExactlyInAnyOrder("background", "surface", "raised", "line", "text", "muted",
                    "accent", "on-accent", "ok", "warning", "error");
            for (String on : List.of("background", "surface", "raised")) {
                for (String text : List.of("text", "muted", "accent", "ok", "warning", "error")) {
                    assertThat(contrast(c.get(text), c.get(on))).as("%s %s on %s", theme, text, on)
                            .isGreaterThanOrEqualTo(4.5);
                }
            }
            assertThat(contrast(c.get("on-accent"), c.get("accent"))).as("%s accent", theme)
                    .isGreaterThanOrEqualTo(4.5);
        }
    }

    private static double contrast(Object a, Object b) {
        double x = luminance((String) a);
        double y = luminance((String) b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double luminance(String colour) {
        double[] weight = {0.2126, 0.7152, 0.0722};
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double v = Integer.parseInt(colour.substring(1 + 2 * i, 3 + 2 * i), 16) / 255.0;
            sum += weight[i] * (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    /** Each command and option has a view and a control, or an exception with its reason. */
    @Test
    void everyCommandAndOptionIsCovered() throws Exception {
        Map<String, Object> table;
        try (InputStream in = PageFilesTest.class.getResourceAsStream("/ui/coverage.json")) {
            table = JsonReader.readObject(new String(in.readAllBytes(), StandardCharsets.UTF_8), LIMITS);
        }
        Map<String, Object> described;
        try (TestSite site = new TestSite(dir)) {
            CliRun run = site.run("describe");
            described = JsonReader.readObject(run.out(), LIMITS);
        }
        Map<String, Object> commands = map(table.get("commands"));
        Set<String> seen = new TreeSet<>();
        List<String> wrong = new ArrayList<>();
        walk(described, commands, seen, wrong);
        commands.keySet().stream().filter(c -> !seen.contains(c)).forEach(c -> wrong.add("gone: " + c));
        same("the global options", names(described), map(table.get("global")), wrong);
        String frame = text(DIR.resolve("app.js"));
        commands.forEach((path, row) -> placed(path, map(row), frame, wrong));
        assertThat(wrong).isEmpty();
    }

    /** The view exists, and the server takes each option that the table gives a control. */
    private static void placed(String path, Map<String, Object> row, String frame, List<String> wrong) {
        if (!row.containsKey("view")) {
            return;
        }
        if (!frame.contains("title: '" + row.get("view") + "'")) {
            wrong.add(path + ": no view " + row.get("view"));
        }
        // The agent starts this command itself: the page gives the text of its configuration only.
        if (path.equals("mcp")) {
            return;
        }
        List<Operations.Operation> found = Operations.ALL.stream()
                .filter(o -> String.join(" ", o.command()).replaceAll(" --.*", "").equals(path)
                        || path.equals("skills") && o.name().equals("skills"))
                .toList();
        if (found.isEmpty()) {
            wrong.add(path + ": no operation");
        }
        Set<String> options = new TreeSet<>();
        found.forEach(o -> {
            o.command().stream().filter(w -> w.startsWith("--")).forEach(w -> options.add(w.replaceAll("=.*", "")));
            // The server names the report and gives it as a download.
            if (o.directory()) {
                options.add("--file");
            }
            o.args().stream().filter(a -> a.option() != null).forEach(a -> options.add(a.option()));
        });
        if (options.contains("--last")) {
            options.add("--limit");
        }
        map(row.get("arguments")).forEach((k, v) -> {
            if (k.startsWith("--") && map(v).containsKey("control") && !options.contains(k)) {
                wrong.add(path + " " + k + ": no operation takes it");
            }
        });
    }

    /** An operation that no view uses would be a way in without a use. */
    @Test
    void aViewUsesEachOperation() throws IOException {
        StringBuilder page = new StringBuilder();
        for (Path p : own()) {
            page.append(text(p));
        }
        assertThat(Operations.ALL.stream().map(Operations.Operation::name)
                .filter(n -> page.indexOf("'" + n + "'") < 0 && page.indexOf(" " + n + ":") < 0)).isEmpty();
    }

    private static void walk(Map<String, Object> c, Map<String, Object> table, Set<String> seen,
            List<String> wrong) {
        String path = String.valueOf(c.get("path")).replaceFirst("^ethip ?", "");
        List<Map<String, Object>> sub = list(c.get("commands"));
        if (!path.isEmpty() && (sub.isEmpty() || path.equals("skills"))) {
            seen.add(path);
            Map<String, Object> row = map(table.get(path));
            if (row == null) {
                wrong.add("no row: " + path);
            } else {
                if (row.containsKey("view") == row.containsKey("exception")) {
                    wrong.add("a view or an exception: " + path);
                }
                Set<String> names = names(c);
                names.remove("--help");
                same(path, names, map(row.get("arguments")), wrong);
            }
        }
        sub.forEach(s -> walk(s, table, seen, wrong));
    }

    private static Set<String> names(Map<String, Object> c) {
        Set<String> names = new TreeSet<>();
        list(c.get("parameters")).forEach(p -> names.add((String) p.get("label")));
        list(c.get("options")).forEach(o -> names.add(String.valueOf(((List<?>) o.get("names")).getLast())));
        return names;
    }

    private static void same(String what, Set<String> names, Map<String, Object> row, List<String> wrong) {
        if (!names.equals(new TreeSet<>(row.keySet()))) {
            wrong.add(what + ": the command has " + names + ", the table " + new TreeSet<>(row.keySet()));
        }
        row.forEach((k, v) -> {
            Object reason = map(v).get("exception");
            if (map(v).containsKey("control") == (reason != null) || "".equals(reason)) {
                wrong.add(what + " " + k + ": give a control or an exception");
            }
        });
    }

    /** The operations of the page are for a person: an AI agent must not get one of them. */
    @Test
    void theToolsOfAnAgentDidNotChange() {
        assertThat(McpTools.TOOLS.stream().map(McpTools.Tool::name)).containsExactly("discover", "identify",
                "list_tags", "read", "get_attribute", "watch", "survey", "snapshot", "audit_health");
        assertThat(McpTools.WRITE_TOOLS.stream().map(McpTools.Tool::name)).containsExactly("write");
    }
}
