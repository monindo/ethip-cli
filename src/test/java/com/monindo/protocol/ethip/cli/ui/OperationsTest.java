package com.monindo.protocol.ethip.cli.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monindo.protocol.ethip.cli.RootCommand;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** The operations of the web page: what becomes a command line, and how a command writes lines. */
class OperationsTest {

    private static Operations.Operation op(String name, boolean change) {
        return Operations.find(name, change).orElseThrow();
    }

    private static final Operations.Names NAMES = new Operations.Names() {
        @Override
        public String file(String id) {
            return id + ".json";
        }

        @Override
        public String config(long index) {
            return "/plant/" + index + ".yaml";
        }
    };

    private static List<String> line(String name, boolean planned, Map<String, Object> args) {
        Operations.Operation o = op(name, planned);
        return Operations.commandLine(o, Operations.call(o, args, NAMES));
    }

    @Test
    void aReadAlwaysHasTheReadOnlyLock() {
        for (Operations.Operation o : Operations.ALL) {
            List<String> line = Operations.commandLine(o, new Operations.Call(List.of(), List.of("a"), List.of()));
            assertThat(line.contains("--read-only")).as(o.name()).isEqualTo(o.mode() == Operations.Mode.READ);
            assertThat(line).as(o.name()).doesNotContain("--yes");
            assertThat(Operations.find(o.name(), o.mode() != Operations.Mode.PLAN)).isEmpty();
        }
        assertThat(Operations.ALL.stream().map(Operations.Operation::name)).doesNotHaveDuplicates();
    }

    /** The commands that pass the safety gate, and those that change files or open a port. */
    @Test
    void eachCommandThatIsNotAReadIsListedHere() {
        Function<Operations.Mode, List<String>> of = m -> Operations.ALL.stream().filter(o -> o.mode() == m)
                .map(Operations.Operation::name).toList();
        assertThat(of.apply(Operations.Mode.PLAN)).containsExactlyInAnyOrder("write", "pccc-write", "attr-set",
                "assembly-set", "service", "reset", "restore", "undo");
        assertThat(of.apply(Operations.Mode.ASK)).containsExactlyInAnyOrder("io-listen", "io-run", "checkout",
                "probe", "probe-write");
        assertThat(of.apply(Operations.Mode.LOCAL)).containsExactlyInAnyOrder("sim", "serve", "serve-check",
                "site-add", "site-set", "site-use", "site-remove", "skills-install", "skills-update", "skills-remove");
    }

    @Test
    void aTextNeverBecomesAnOption() {
        Operations.Operation write = op("write", true);
        Operations.Call call = Operations.call(write, Map.of("device", "--yes", "slot", 3L, "name", "It's", "values",
                List.of("-5")), NAMES);
        List<String> line = Operations.commandLine(write, call);
        assertThat(line.subList(line.indexOf("--"), line.size())).containsExactly("--", "--yes", "It's", "-5");
        assertThat(line).contains("--slot=3");
        assertThat(Operations.shown(List.of("--site=a b"), write, call))
                .isEqualTo("ethip '--site=a b' write --slot=3 -- --yes 'It'\\''s' -5");
    }

    @Test
    void flagsListsFilesAndConfigurationsBecomeOptions() {
        assertThat(line("io-listen", false, Map.of("device", "d", "input", "100:32", "heartbeat", 152L, "listenOnly",
                true))).containsExactly("io", "listen", "--output=json", "--input=100:32", "--heartbeat=152",
                        "--listen-only", "--", "d");
        assertThat(line("probe", false, Map.of("device", "d", "tags", List.of("A", "--b"), "noConnections", false)))
                .containsExactly("probe", "--output=json", "--tag=A", "--tag=--b", "--", "d");
        assertThat(line("diff-live", false, Map.of("first", "f1", "device", "d"))).endsWith("--", "in1/f1.json", "d");
        assertThat(line("diff", false, Map.of("first", "f1", "second", "f1"))).endsWith("in1/f1.json", "in2/f1.json");
        assertThat(line("serve", false, Map.of("file", 2L))).containsExactly("serve", "--", "/plant/2.yaml");
        Operations.Operation sim = op("sim", false);
        assertThat(Operations.shown(List.of(), sim, Operations.call(sim, Map.of("from", "f1", "bind", "h:1"), NAMES)))
                .isEqualTo("ethip sim --from=f1.json --bind=h:1");
        for (Map<String, Object> wrong : List.<Map<String, Object>>of(Map.of("first", 1L), Map.of("first",
                "f".repeat(40)))) {
            assertThatThrownBy(() -> line("tags-check", false, wrong)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> line("completion", false, Map.of("shell", "cmd")))
                .hasMessageContaining("bash, zsh");
        assertThatThrownBy(() -> line("probe", false, Map.of("device", "d", "noConnections", "yes")))
                .hasMessageContaining("true or false");
        assertThatThrownBy(() -> line("serve", false, Map.of("file", "/etc/x")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void eachLineGoesOutWhenItIsComplete() {
        List<String> got = new ArrayList<>();
        Lines lines = new Lines(got::add, 5);
        lines.write("ab".toCharArray(), 0, 2);
        lines.flush();
        assertThat(got).isEmpty();
        lines.write("c\n\n123456789\nend".toCharArray(), 0, 16);
        assertThat(got).containsExactly("abc", "12345");
        assertThat(lines.cut()).isTrue();
        lines.close();
        assertThat(got).containsExactly("abc", "12345", "end");
    }

    @Test
    void theSettingsBecomeGlobalOptions() {
        assertThat(new Settings(null, null, null, null, false).globals()).isEmpty();
        List<String> all = new Settings("a", "b", "1:2", "1s", true).globals();
        RootCommand root = new RootCommand();
        new picocli.CommandLine(root).parseArgs(all.toArray(String[]::new));
        assertThat(List.of(root.site(), root.broadcast(), root.originator(), root.timeout()))
                .containsExactly("a", "b", "1:2", "1s");
        assertThat(root.anomalyReports()).isTrue();
    }
}
