package com.monindo.protocol.ethip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.json.JsonReader;
import org.junit.jupiter.api.Test;

class MainTest {

    @Test
    void versionGivesTheVersionsInTableAndJson() {
        CliRun json = CliRun.of("version");
        assertThat(json.code()).isZero();
        assertThat(json.out()).contains("\"schema\": \"ethip-cli/version/1\"").contains("ethip-client");
        assertThat(CliRun.onTerminal("version").out()).startsWith("ethip ");
        assertThat(CliRun.of("--version").out()).startsWith("ethip ");
    }

    @Test
    void describeIsJsonByDefault() {
        CliRun r = CliRun.of("describe");
        assertThat(r.code()).isZero();
        assertThat(r.out()).contains("ethip-cli/describe/1").contains("exitCodes");
    }

    @Test
    void usageErrorsGiveCode2() {
        assertThat(CliRun.of().code()).isEqualTo(2);
        assertThat(CliRun.of("nothing").code()).isEqualTo(2);
        assertThat(CliRun.of("version", "-o", "csv").code()).isEqualTo(2);
        assertThat(CliRun.of("version", "-o", "xml").err()).contains("expected one of");
    }

    @Test
    void helpIsNotAFailure() {
        assertThat(CliRun.of("--help").code()).isZero();
        assertThat(CliRun.of("version", "--help").out()).contains("--output");
    }
}
