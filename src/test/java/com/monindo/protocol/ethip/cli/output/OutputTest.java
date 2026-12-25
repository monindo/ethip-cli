package com.monindo.protocol.ethip.cli.output;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class OutputTest {

    @Test
    void tablesAlignAndEscapeDeviceText() {
        Table t = new Table("NAME", "N").row("a\u001b[2J", 1).row((Object) null);
        assertThat(t.size()).isEqualTo(2);
        assertThat(t.render().lines()).containsExactly("NAME        N", "a\\u001b[2J  1", "");
    }

    @Test
    void csvCellsThatStartAFormulaAreNeutralised() {
        for (String formula : new String[] {"=cmd", "+cmd", "-cmd", "@cmd", "\tcmd", "\rcmd", "=1+1", "-1+cmd"}) {
            assertThat(Csv.parse(Csv.line(List.of(formula)).replace("\r\n", ""))).as(formula)
                    .first().asString().startsWith("'");
        }
        for (String plain : new String[] {"-1", "+2.5", "-1.0E-5", "-Infinity", "a=b", "'=x", ""}) {
            assertThat(Csv.field(plain)).isEqualTo(plain);
        }
    }

    @Test
    void csvQuotesAndParsesBack() {
        String line = Csv.line(Arrays.asList("a,b", "say \"hi\"", " pad ", null, "x"));
        assertThat(line).isEqualTo("\"a,b\",\"say \"\"hi\"\"\",\" pad \",,x\r\n");
        assertThat(Csv.parse(line.strip())).containsExactly("a,b", "say \"hi\"", " pad ", "", "x");
        assertThat(Csv.parse(" a , \"b\" ,c")).isEqualTo(List.of("a", "b", "c"));
        assertThatThrownBy(() -> Csv.parse("\"open")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Csv.parse("\"a\"b")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void controlCharactersAndLoneSurrogatesAreEscaped() {
        assertThat(Text.escape(null)).isEmpty();
        assertThat(Text.escape("plain")).isEqualTo("plain");
        assertThat(Text.escape("a\n\r\t\u0001\u2028")).isEqualTo("a\\n\\r\\t\\u0001\\u2028");
        assertThat(Text.escape("😀\ud800x\udc00")).isEqualTo("😀\\ud800x\\udc00");
        assertThat(Text.oneLine("  " + "a".repeat(400))).hasSize(301).endsWith("…");
        assertThat(Text.oneLine(null)).isEmpty();
    }
}
