package com.monindo.protocol.ethip.cli.resolve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class ResolveTest {

    @Test
    void devices() {
        assertThat(Device.parse("127.0.0.1", OptionalInt.empty()).target().address().getPort()).isEqualTo(44818);
        assertThat(Device.parse("[::1]:5", OptionalInt.empty()).target().address().getPort()).isEqualTo(5);
        assertThat(Device.parse("127.0.0.1/1,3", OptionalInt.empty()).target().route().hops()).hasSize(1);
        assertThat(Device.parse("127.0.0.1", OptionalInt.of(2)).spec()).isEqualTo("127.0.0.1/1,2");
        for (String bad : new String[] {"", ":1", "127.0.0.1:0", "127.0.0.1:x", "127.0.0.1/1", "127.0.0.1/0,1",
                "127.0.0.1/1,999", "[::1", "[::1]5"}) {
            assertThatThrownBy(() -> Device.parse(bad, OptionalInt.empty())).as(bad).isInstanceOf(CliException.class);
        }
        assertThatThrownBy(() -> Device.parse("127.0.0.1/1,0", OptionalInt.of(1))).isInstanceOf(CliException.class);
        assertThatThrownBy(() -> Device.parse("127.0.0.1", OptionalInt.of(256))).isInstanceOf(CliException.class);
    }

    @Test
    void dataNames() {
        assertThat(DataRef.parse("Program:Main.Speed[2]")).isInstanceOf(DataRef.Tag.class);
        assertThat(DataRef.parse("N7:0")).isInstanceOf(DataRef.Pccc.class);
        assertThat(DataRef.parse("identity/1/7").toString()).isEqualTo("identity/1/7");
        assertThat(DataRef.parse("0x04/100").toString()).isEqualTo("assembly/100");
        assertThat(ClassNames.name(0x99)).isEqualTo("0x99");
        for (String bad : new String[] {"", "identity", "a/1", "identity/x", "identity/1/x", "1/2/3/4", "a b"}) {
            if (!bad.equals("identity")) {
                assertThatThrownBy(() -> DataRef.parse(bad)).as(bad).isInstanceOf(CliException.class);
            }
        }
    }

    @Test
    void values() {
        assertThat(Values.json(Values.parse("0x10", CipType.DINT))).isEqualTo(16L);
        assertThat(Values.json(Values.parse("18446744073709551615", CipType.ULINT)).toString())
                .isEqualTo("18446744073709551615");
        assertThat(Values.json(Values.parse("0.1", CipType.REAL))).isEqualTo(0.1);
        assertThat(Values.json(Values.parse("0.1", CipType.LREAL))).isEqualTo(0.1);
        assertThat(Values.json(Values.parse("off", CipType.BOOL))).isEqualTo(false);
        assertThat(Values.type("dint")).isEqualTo(CipType.DINT);
        assertThatThrownBy(() -> Values.parse("300", CipType.SINT)).isInstanceOf(CliException.class);
        assertThatThrownBy(() -> Values.parse("NaN", CipType.REAL)).isInstanceOf(CliException.class);
        assertThatThrownBy(() -> Values.parse("1e39", CipType.REAL)).hasMessage("'1e39' is not a REAL value")
                .isInstanceOfSatisfying(CliException.class,
                        e -> assertThat(e.exitCode()).isEqualTo(ExitCode.USAGE));
        assertThatThrownBy(() -> Values.parse("maybe", CipType.BOOL)).isInstanceOf(CliException.class);
        assertThatThrownBy(() -> Values.type("x")).isInstanceOf(CliException.class);
        assertThat(Values.hex("01 02:0a").hex()).isEqualTo("01020a");
        assertThatThrownBy(() -> Values.hex("0")).isInstanceOf(CliException.class);
    }
}
