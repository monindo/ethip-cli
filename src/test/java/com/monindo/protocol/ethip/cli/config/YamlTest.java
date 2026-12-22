package com.monindo.protocol.ethip.cli.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monindo.protocol.ethip.cli.CliException;
import java.util.List;
import org.junit.jupiter.api.Test;

class YamlTest {

    @Test
    void readsMapsAndLists() {
        Yaml.YamlMap m = Yaml.readMap("a: 1\nb: [x, y]\nc: {d: true}\ne: ~\n", "f.yaml");
        assertThat(m.text("a")).contains("1");
        assertThat(m.list("b")).extracting(Yaml.YamlValue::text).containsExactly("x", "y");
        assertThat(m.map("c").orElseThrow().bool("d")).contains(true);
        assertThat(m.has("e")).isFalse();
        assertThat(m.keys()).containsExactly("a", "b", "c", "e");
        assertThat(m.integer("a", 0, 5)).hasValue(1);
        assertThatThrownBy(() -> m.integer("a", 2, 5)).hasMessageContaining("f.yaml:1:4");
        assertThat(m.value("c").orElseThrow().isMap()).isTrue();
        m.noOtherKeys();
        assertThat(Yaml.readMap("", "empty.yaml").keys()).isEmpty();
        List<Yaml.YamlValue> list = Yaml.readList("- a\n- b: c\n", "l.yaml");
        assertThat(list).hasSize(2);
        assertThat(list.get(1).where()).isEqualTo("l.yaml:2:3");
        assertThat(Yaml.readList("", "e.yaml")).isEmpty();
        assertThat(Yaml.readMap("a: x\n", "f").list("a")).extracting(Yaml.YamlValue::text).containsExactly("x");
    }

    @Test
    void refusesUnsafeOrWrongDocuments() {
        bad("a: 1\na: 2\n", "given twice");
        bad("a: &x [1]\nb: *x\nc: *x\nd: *x\ne: *x\nf: *x\ng: *x\nh: *x\ni: *x\nj: *x\nk: *x\nl: *x\n", "");
        bad("a: " + "[".repeat(40) + "]".repeat(40) + "\n", "deeper");
        assertThatThrownBy(() -> Yaml.readMap("a: !custom x\n", "bad.yaml").text("a")).hasMessageContaining("tags");
        bad("[a, b]\n", "");
        bad("a: [unclosed\n", "");
        bad("? [a]\n: b\n", "");
        bad("a: b\n---\nc: d\n", "");
        assertThatThrownBy(() -> Yaml.readMap("a: 1\n", "f").map("a")).isInstanceOf(CliException.class);
        assertThatThrownBy(() -> Yaml.readMap("a: [1]\n", "f").text("a")).isInstanceOf(CliException.class);
        assertThatThrownBy(() -> Yaml.readList("a: 1\n", "f")).isInstanceOf(CliException.class);
        assertThat(Yaml.readMap("a: it's [" + "[".repeat(40) + "\n", "f").text("a")).contains("it's " + "[".repeat(41));
        bad("a:\n" + "- ".repeat(40) + "x\n", "deeper");
        StringBuilder nested = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            nested.append("  ".repeat(i)).append("k").append(i).append(":\n");
        }
        nested.append("  ".repeat(40)).append("v: 1\n");
        bad(nested.toString(), "deeper");
        bad("x".repeat(Yaml.MAX_CODE_POINTS + 1), "");
        assertThat(Yaml.readMap("a: '[[[[' # [[[[\nb: \"{{{{\"\n", "f").text("a")).contains("[[[[");
    }

    private static void bad(String text, String message) {
        assertThatThrownBy(() -> Yaml.readMap(text, "bad.yaml")).isInstanceOf(CliException.class)
                .hasMessageContaining("bad.yaml").hasMessageContaining(message);
    }
}
