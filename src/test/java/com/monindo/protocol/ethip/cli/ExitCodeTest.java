package com.monindo.protocol.ethip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.CipException;
import com.monindo.protocol.ethip.CipStatus;
import com.monindo.protocol.ethip.ConnectionClosedException;
import com.monindo.protocol.ethip.EncapsulationException;
import com.monindo.protocol.ethip.EthipTimeoutException;
import com.monindo.protocol.ethip.MalformedMessageException;
import java.util.Arrays;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

class ExitCodeTest {

    @Test
    void theNumbersAreStable() {
        assertThat(Arrays.stream(ExitCode.values()).map(ExitCode::code))
                .containsExactly(0, 1, 2, 3, 4, 5, 6, 130, 143);
    }

    @Test
    void eachLibraryFailureHasItsCode() {
        assertThat(ExitCode.of(new EthipTimeoutException("x"))).isEqualTo(ExitCode.NO_ANSWER);
        assertThat(ExitCode.of(new ConnectionClosedException("x"))).isEqualTo(ExitCode.NO_ANSWER);
        assertThat(ExitCode.of(new CipException(CipStatus.of(5)))).isEqualTo(ExitCode.DEVICE_ERROR);
        assertThat(ExitCode.of(new EncapsulationException(1))).isEqualTo(ExitCode.DEVICE_ERROR);
        assertThat(ExitCode.of(new MalformedMessageException("x"))).isEqualTo(ExitCode.DEVICE_ERROR);
        assertThat(ExitCode.of(new CompletionException(new EthipTimeoutException("x")))).isEqualTo(ExitCode.NO_ANSWER);
        assertThat(ExitCode.of(new CliException(ExitCode.REFUSED, "no"))).isEqualTo(ExitCode.REFUSED);
        assertThat(ExitCode.of(new IllegalStateException())).isEqualTo(ExitCode.INTERNAL);
    }
}
