package com.monindo.protocol.ethip.cli.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.json.Json;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** The jobs of the web page: order, limits, events and stop. */
@Timeout(60)
class JobsTest {

    private final List<String> dropped = Collections.synchronizedList(new ArrayList<>());
    private final Jobs jobs = new Jobs(Clock.systemUTC(), line -> { }, dropped::add);
    private final CountDownLatch gate = new CountDownLatch(1);

    @AfterEach
    void close() {
        gate.countDown();
        jobs.close();
    }

    private static Jobs.Spec spec(boolean change, boolean lines, Duration limit) {
        return new Jobs.Spec("op", "ethip op", change, false, lines, limit, "", null, false);
    }

    private static Jobs.Spec read() {
        return spec(false, false, Duration.ofMinutes(1));
    }

    private Map<String, Object> hold() {
        try {
            gate.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return Map.of("code", 0);
    }

    private String until(String job, String text) throws InterruptedException {
        long after = 0;
        while (true) {
            Map<String, Object> m = jobs.events(after, job, Duration.ofSeconds(5));
            String s = Json.write(m, false);
            if (s.contains(text)) {
                return s;
            }
            after = (Long) m.get("next");
        }
    }

    @Test
    void changesRunOneAfterTheOther() throws Exception {
        AtomicInteger now = new AtomicInteger();
        List<Integer> most = Collections.synchronizedList(new ArrayList<>());
        String last = null;
        for (int i = 0; i < 6; i++) {
            last = jobs.start(spec(true, false, Duration.ofMinutes(1)), (sink, stop) -> {
                most.add(now.incrementAndGet());
                Thread.yield();
                now.decrementAndGet();
                return Map.of("code", 0);
            }).orElseThrow();
        }
        until(last, "\"end\"");
        assertThat(most).hasSize(6).containsOnly(1);
    }

    @Test
    void aJobInTheQueueThatIsStoppedNeverStarts() throws Exception {
        jobs.start(spec(true, false, Duration.ofMinutes(1)), (sink, stop) -> hold());
        AtomicInteger ran = new AtomicInteger();
        String second = jobs.start(spec(true, false, Duration.ofMinutes(1)), (sink, stop) -> {
            ran.incrementAndGet();
            return Map.of("code", 0);
        }).orElseThrow();
        assertThat(jobs.cancel(second)).isTrue();
        assertThat(jobs.active()).isTrue();
        gate.countDown();
        assertThat(until(second, "\"end\"")).contains("Nothing was sent");
        assertThat(ran).hasValue(0);
        assertThat(jobs.cancel(second)).isFalse();
        assertThat(jobs.cancel("other")).isFalse();
    }

    @Test
    void theNumberOfJobsHasALimit() {
        for (int i = 0; i < Jobs.MAX_LONG; i++) {
            assertThat(jobs.start(spec(false, true, Duration.ofMinutes(1)), (sink, stop) -> hold())).isPresent();
        }
        assertThat(jobs.start(spec(false, true, Duration.ofMinutes(1)), (sink, stop) -> hold())).isEmpty();
        for (int i = Jobs.MAX_LONG; i < Jobs.MAX_ACTIVE; i++) {
            assertThat(jobs.start(read(), (sink, stop) -> hold())).isPresent();
        }
        assertThat(jobs.start(read(), (sink, stop) -> hold())).isEmpty();
    }

    @Test
    void oldEventsAndOldJobsGoFirstAndTheLossIsShown() throws Exception {
        String big = jobs.start(read(), (sink, stop) -> {
            for (int i = 0; i < Jobs.MAX_EVENTS + 10; i++) {
                sink.data("{\"i\":" + i + "}");
            }
            sink.note("x".repeat(5000));
            return Map.of("code", 0);
        }).orElseThrow();
        until(big, "\"end\"");
        String all = Json.write(jobs.events(0, big, Duration.ZERO), false) + Json.write(jobs.list(), false);
        assertThat(all).doesNotContain("{\"i\":0}").contains("{\"i\":" + (Jobs.MAX_EVENTS + 9) + "}", "…")
                .doesNotContain("\"lost\":0");
        for (int i = 0; i < Jobs.MAX_KEPT + 5; i++) {
            until(jobs.start(read(), (sink, stop) -> Map.of("code", 0)).orElseThrow(), "\"end\"");
        }
        assertThat((List<?>) jobs.list().get("jobs")).hasSizeLessThanOrEqualTo(Jobs.MAX_KEPT);
        assertThat(Json.write(jobs.events(0, big, Duration.ZERO), false)).contains("\"events\":[]");
    }

    @Test
    void aLargeAnswerComesInParts() throws Exception {
        String text = "\"" + "y".repeat(3 << 20) + "\"";
        String job = jobs.start(read(), (sink, stop) -> {
            sink.data(text);
            sink.data(text);
            return Map.of("code", 0);
        }).orElseThrow();
        while (jobs.active()) {
            Thread.sleep(5);
        }
        Map<String, Object> first = jobs.events(0, job, Duration.ZERO);
        assertThat(first).containsEntry("more", true);
        assertThat(jobs.events((Long) first.get("next"), job, Duration.ZERO)).containsEntry("more", false);
    }

    @Test
    void aJobStopsAtItsTimeLimit() throws Exception {
        String job = jobs.start(spec(false, true, Duration.ofMillis(50)), (sink, stop) -> {
            while (!stop.requested()) {
                Thread.onSpinWait();
            }
            return Map.of("code", 0);
        }).orElseThrow();
        assertThat(until(job, "\"end\"")).isNotNull();
        assertThat(Json.write(jobs.events(0, job, Duration.ZERO), false)).contains("time limit");
    }

    @Test
    void aQuestionWaitsForOneAnswerOfThePerson() throws Exception {
        List<Boolean> got = Collections.synchronizedList(new ArrayList<>());
        String job = jobs.start(spec(true, false, Duration.ofMinutes(1)), (sink, stop) -> {
            got.add(sink.ask(List.of(Map.of("target", "A")), "plc"));
            got.add(sink.ask(List.of(), null));
            got.add(sink.ask(List.of(), null));
            return Map.of("code", 0);
        }).orElseThrow();
        assertThat(jobs.changing()).isTrue();
        String q = question(job);
        assertThat(jobs.answer(job, "q", true, "plc")).isEqualTo(Jobs.Answer.GONE);
        assertThat(jobs.answer("j9", q, true, "plc")).isEqualTo(Jobs.Answer.GONE);
        assertThat(jobs.answer(job, q, true, null)).isEqualTo(Jobs.Answer.WRONG_NAME);
        assertThat(jobs.answer(job, q, true, "plc")).isEqualTo(Jobs.Answer.TAKEN);
        String second = q;
        while (second.equals(q)) {
            second = question(job);
        }
        assertThat(jobs.answer(job, q, true, "plc")).isEqualTo(Jobs.Answer.GONE);
        // A stop answers no, and the next question is not asked.
        jobs.cancel(job);
        until(job, "\"end\"");
        assertThat(got).containsExactly(true, false, false);
        assertThat(jobs.changing()).isFalse();
    }

    @SuppressWarnings("unchecked")
    private String question(String job) {
        while (true) {
            for (Object o : (List<?>) jobs.list().get("jobs")) {
                Map<String, Object> m = (Map<String, Object>) o;
                if (m.get("id").equals(job) && m.get("question") != null) {
                    return (String) ((Map<String, Object>) m.get("question")).get("id");
                }
            }
            Thread.onSpinWait();
        }
    }

    @Test
    void aPlanDoesNotWaitForALongChange() throws Exception {
        jobs.start(spec(true, false, Duration.ofMinutes(1)), (sink, stop) -> hold());
        String plan = jobs.start(new Jobs.Spec("op", "ethip op", true, true, false, Duration.ofMinutes(1), "",
                null, false),
                (sink, stop) -> Map.of("code", 0)).orElseThrow();
        assertThat(until(plan, "\"end\"")).isNotNull();
    }

    @Test
    void aJobWithFilesStaysLongerThanAReading() throws Exception {
        String report = jobs.start(read(), (sink, stop) -> {
            sink.step("one", null, 1, 2);
            return Map.of("code", 0, "files", List.of(Map.of("id", "f1")));
        }).orElseThrow();
        until(report, "\"end\"");
        assertThat(Json.write(jobs.events(0, report, Duration.ZERO), false)).contains("\"step\":\"one\"");
        for (int i = 0; i < Jobs.MAX_KEPT + 5; i++) {
            until(jobs.start(read(), (sink, stop) -> Map.of("code", 0)).orElseThrow(), "\"end\"");
        }
        assertThat(Json.write(jobs.list(), false)).contains("\"id\":\"" + report + "\"");
        assertThat(dropped).doesNotContain(report).hasSize(6);
    }

    @Test
    void aJobThatFailsWithAnErrorStillEnds() throws Exception {
        // No stack trace: the thread of the job prints the error when it ends.
        Error error = new Error("the task has no memory", null, false, false) { };
        String failed = jobs.start(spec(true, false, Duration.ofMinutes(1)), (sink, stop) -> {
            throw error;
        }).orElseThrow();
        assertThat(until(failed, "\"end\"")).contains("internal error");
        assertThat(jobs.changing()).isFalse();
        // The next change is not kept waiting.
        String next = jobs.start(spec(true, false, Duration.ofMinutes(1)), (sink, stop) -> Map.of("code", 0))
                .orElseThrow();
        assertThat(until(next, "\"end\"")).contains("\"code\":0");
    }

    @Test
    void nothingStartsAfterTheEnd() {
        jobs.close();
        assertThat(jobs.start(read(), (sink, stop) -> Map.of())).isEqualTo(Optional.empty());
    }
}
