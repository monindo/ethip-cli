package com.monindo.protocol.ethip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.command.HelpOption;
import com.monindo.protocol.ethip.diagnostics.DiagnosticEvent;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class ContextTest {

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    private Context context(String... args) {
        RootCommand root = new RootCommand();
        new CommandLine(root).parseArgs(args);
        return new Context(out, err, false, root, new Host(Map.of(), Path.of("home"), "Linux", question -> Optional.empty(), Clock.systemUTC(), Path.of("")));
    }

    @Test
    void eventsAreWarningsOrTracesAndDeviceTextIsEscaped() {
        Context c = context("--verbose");
        c.libraryEvent(new DiagnosticEvent(DiagnosticEvent.Type.SECURITY_MALFORMED, "192.0.2.1", "bad\u001b"));
        c.libraryEvent(new DiagnosticEvent(DiagnosticEvent.Type.SUCCESS, "", "ok"));
        assertThat(err.toString()).contains("warning: SECURITY_MALFORMED 192.0.2.1: bad\\u001b")
                .contains("> event SUCCESS: ok");
        assertThat(c.terminal()).isFalse();
        assertThat(c.host().environment().keySet()).isEmpty();
        assertThat(c.options().verbose()).isTrue();
    }

    @Test
    void quietKeepsDiagnosticsOnly() {
        Context c = context("--quiet");
        c.note("note");
        c.trace("trace");
        c.diagnostic("error");
        c.print("data");
        assertThat(err.toString().strip()).isEqualTo("error");
        assertThat(out.toString()).isEqualTo("data");
    }

    @Test
    void globalOptionsAreRead() {
        RootCommand r = context("--site", "a", "--broadcast", "192.0.2.255", "--originator", "1:2", "--timeout",
                "1s", "--yes", "--dry-run", "--read-only", "--anomaly-reports").options();
        assertThat(r.site()).isEqualTo("a");
        assertThat(r.broadcast()).isEqualTo("192.0.2.255");
        assertThat(r.originator()).isEqualTo("1:2");
        assertThat(r.timeout()).isEqualTo("1s");
        assertThat(r.yes() && r.dryRun() && r.readOnly() && r.anomalyReports()).isTrue();
        assertThat(new HelpOption().given()).isFalse();
    }
}
