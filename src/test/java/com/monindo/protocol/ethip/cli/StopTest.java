package com.monindo.protocol.ethip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.StringWriter;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link Stop}: what the end of the process waits for. */
class StopTest {

    @TempDir
    private Path dir;

    private final StringWriter err = new StringWriter();

    private Stop stop(TestSite site, Duration limit) {
        return new Stop(new Context(new StringWriter(), err, false, new RootCommand(),
                site.host(java.io.InputStream.nullInputStream())), limit, "stopping: a note");
    }

    @Test
    void theProcessEndsAtOnceWhenThereIsNothingToFinish() {
        try (TestSite site = new TestSite(dir); Stop stop = stop(site, Duration.ofSeconds(60))) {
            long start = System.nanoTime();
            stop.request();
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
            // A command that starts its work now must see it.
            stop.hold();
            assertThat(stop.requested()).isTrue();
            assertThat(err.toString()).isEmpty();
        }
    }

    @Test
    void theProcessWaitsForACommandThatHoldsIt() throws InterruptedException {
        try (TestSite site = new TestSite(dir)) {
            Stop stop = stop(site, Duration.ofSeconds(60));
            stop.hold();
            Thread hook = Thread.ofPlatform().start(stop::request);
            assertThat(stop.pause(Duration.ofSeconds(30))).isTrue();
            // The idle datagrams at the end of an I/O connection need their time also now.
            long start = System.nanoTime();
            stop.complete(Duration.ofMillis(300));
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThan(Duration.ofMillis(250));
            assertThat(hook.isAlive()).isTrue();
            stop.close();
            hook.join(10_000);
            assertThat(hook.isAlive()).isFalse();
            assertThat(err.toString()).contains("stopping: a note").doesNotContain("before the command finished");
        }
    }

    /** In a job of the web page, the signal of the job takes the place of the end of the process. */
    @Test
    void aJobStopsByItsSignalAndNothingWaits() {
        try (TestSite site = new TestSite(dir)) {
            StopSignal signal = new StopSignal();
            Context context = new Context(new StringWriter(), err, false, new RootCommand(), site.host(
                    java.io.InputStream.nullInputStream()).forPage(q -> java.util.Optional.empty(), signal, Progress.NONE));
            try (Stop stop = new Stop(context, Duration.ofSeconds(60), "stopping: a note")) {
                stop.hold();
                assertThat(stop.pause(Duration.ofMillis(10))).isFalse();
                signal.request();
                signal.request();
                assertThat(stop.requested()).isTrue();
                assertThat(stop.pause(Duration.ofSeconds(30))).isTrue();
            }
            assertThat(err.toString()).containsOnlyOnce("stopping: a note");
            try (Stop late = new Stop(context, Duration.ofSeconds(60), "x")) {
                assertThat(late.requested()).isTrue();
            }
        }
    }
}
