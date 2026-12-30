package com.monindo.protocol.ethip.cli.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monindo.protocol.ethip.EthipTimeoutException;
import com.monindo.protocol.ethip.MalformedMessageException;
import com.monindo.protocol.ethip.cli.CliRun;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.RootCommand;
import com.monindo.protocol.ethip.cli.TestSite;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.SafetyGate;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The values that {@code checkout} and {@code undo} cannot put back are in their result. */
class NotRestoredTest {

    @TempDir
    private Path dir;
    private TestSite site;

    @BeforeEach
    void start() {
        site = new TestSite(dir);
    }

    @AfterEach
    void stop() {
        site.close();
    }

    /** A way to the device that cuts the network at the write with this number. */
    private Relay lostAt(int number, Relay.Reply fate) throws IOException {
        AtomicInteger writes = new AtomicInteger();
        return new Relay(site.device(), s -> s == 0x4D && writes.incrementAndGet() == number ? fate
                : Relay.Reply.PASS);
    }

    private void plan(String address, String more) throws IOException {
        Files.writeString(dir.resolve("plan.yaml"), "steps:\n  - { name: one, device: '" + address
                + "', write: Counter, value: 9" + more + " }\n  - { name: two, device: '" + address
                + "', read: Speed, equals: 0 }\n");
    }

    @Test
    void aCheckoutNamesTheValueThatDidNotGoBack() throws IOException {
        try (Relay relay = lostAt(2, Relay.Reply.DEAD)) {
            plan(relay.address(), "");
            CliRun r = site.run("--yes", "checkout", "plan.yaml");
            assertThat(r.code()).isEqualTo(6);
            assertThat(r.out()).contains("\"notRestored\"", "\"target\": \"Counter\"", "\"before\": 7");
            assertThat(r.err()).contains("NOT PUT BACK: Counter on " + relay.address() + ", value 7");
        }
    }

    @Test
    void aWriteWithoutAnAnswerCanBeInTheDevice() throws IOException {
        try (Relay relay = lostAt(1, Relay.Reply.CUT)) {
            plan(relay.address(), "");
            assertThat(site.run("--yes", "checkout", "plan.yaml").out()).contains("can hold the new value");
            assertThat(site.integer("Counter")).isEqualTo(9);
        }
        try (Relay relay = lostAt(1, Relay.Reply.CUT)) {
            plan(relay.address(), ", restore: false");
            assertThat(site.run("--yes", "checkout", "plan.yaml").out()).contains("\"notRestored\": []");
        }
    }

    @Test
    void aLostAuditTrailDoesNotKeepTheValueInTheDevice() throws IOException {
        // The trail goes away while the first write is on its way.
        try (Relay relay = new Relay(site.device(), s -> {
            if (s == 0x4D) {
                block();
            }
            return Relay.Reply.PASS;
        })) {
            plan(relay.address(), "");
            CliRun r = site.run("--yes", "checkout", "plan.yaml");
            assertThat(r.code()).as(r.err()).isEqualTo(1);
            assertThat(site.integer("Counter")).isEqualTo(7);
            assertThat(r.out()).contains("not run: the audit trail", "\"notRestored\": []");
        }
    }

    private void block() {
        try {
            Path trail = dir.resolve("state/audit.jsonl");
            if (Files.isRegularFile(trail)) {
                Files.delete(trail);
                Files.createDirectory(trail);
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void anAnswerThatTheLibraryCannotUseFailsItsStepOnly() {
        // The library gives such a failure in a CompletionException, or as it is.
        assertThatThrownBy(() -> CheckoutCommand.exchange(() -> {
            throw new CompletionException(new IllegalStateException("a short answer"));
        })).isInstanceOf(MalformedMessageException.class).hasMessage("unexpected: a short answer");
        assertThatThrownBy(() -> CheckoutCommand.exchange(() -> {
            throw new IllegalArgumentException("not a value");
        })).isInstanceOf(MalformedMessageException.class).hasMessage("unexpected: not a value");
        EthipTimeoutException late = new EthipTimeoutException("late");
        assertThatThrownBy(() -> CheckoutCommand.exchange(() -> {
            throw late;
        })).isSameAs(late);
        assertThat(CheckoutCommand.exchange(() -> 7)).isEqualTo(7);
    }

    @Test
    void theAuditTrailHasARequestThatFailedInTheLibrary() throws IOException {
        try (Context context = new Context(new StringWriter(), new StringWriter(), false, new RootCommand(),
                site.host(InputStream.nullInputStream()))) {
            SafetyGate gate = new SafetyGate(context, "checkout");
            Change change = new Change(site.device(), "write", "Counter", 7, 9);
            // The request can be in the device: the write and the write back have their line.
            CompletionException failure = new CompletionException(new IllegalStateException("a short answer"));
            assertThatThrownBy(() -> gate.send(change, c -> {
                throw failure;
            })).isSameAs(failure);
            assertThatThrownBy(() -> gate.restore(change, c -> {
                throw failure;
            })).isSameAs(failure);
            CompletionException late = new CompletionException(new EthipTimeoutException("late"));
            assertThatThrownBy(() -> gate.send(change, c -> {
                throw late;
            })).isSameAs(late);
        }
        assertThat(Files.readAllLines(dir.resolve("state/audit.jsonl"))).hasSize(3).satisfiesExactly(
                line -> assertThat(line).contains("\"target\":\"Counter\"", "\"result\":\"failed\""),
                line -> assertThat(line).contains("\"result\":\"failed\""),
                line -> assertThat(line).contains("\"result\":\"timeout\""));
    }

    @Test
    void anUndoNamesWhatItDidNotWriteBack() throws IOException {
        try (Relay relay = lostAt(4, Relay.Reply.DEAD)) {
            Files.writeString(dir.resolve("plan.yaml"), "steps:\n  - { device: '" + relay.address()
                    + "', write: Counter, value: 9, restore: false }\n  - { device: '" + relay.address()
                    + "', write: Run, value: 1, restore: false }\n");
            assertThat(site.run("--yes", "checkout", "plan.yaml").code()).isZero();
            CliRun r = site.run("--yes", "undo");
            assertThat(r.code()).as(r.err()).isEqualTo(3);
            assertThat(r.out()).contains("\"sent\": false", "\"notRestored\": [\n");
            assertThat(r.out().split("\"reason\"")).hasSize(2);
            assertThat(site.run("--yes", "undo").out()).as("a refusal before the first write").doesNotContain(
                    "\"reason\": \"refused");
        }
    }
}
