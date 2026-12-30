package com.monindo.protocol.ethip.cli.ui;

import com.monindo.protocol.ethip.cli.StopSignal;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.output.Text;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * The jobs of the web page. A job runs one command and gives numbered events: a page that loads again goes on after
 * the last number that it has. Jobs that only read run at the same time; jobs that can change a device run one after
 * the other. Every number of jobs, events and characters has a limit. Thread-safe.
 */
final class Jobs implements AutoCloseable {

    /** The most jobs that wait or run. */
    static final int MAX_ACTIVE = 32;
    /** The most jobs that give data until they are stopped. */
    static final int MAX_LONG = 8;
    /** The most jobs that are kept, with those that ended. */
    static final int MAX_KEPT = 64;
    /** The most events that one job keeps. */
    static final int MAX_EVENTS = 5000;
    /** The most characters of the events and the result of one job. */
    static final int MAX_JOB_CHARS = 16 << 20;
    /** The most characters of all jobs: older jobs that ended go first. */
    static final long MAX_CHARS = 64L << 20;
    /** The most characters of one answer to a page; one larger event goes alone. */
    static final int MAX_BATCH_CHARS = 4 << 20;
    /** The longest time that the end of the server waits for the jobs that only read, in seconds. */
    static final int STOP_WAIT_SECONDS = 10;
    /** The same for a change: it puts values back and closes connections, with ten requests of 60 s at most. */
    static final int CHANGE_WAIT_SECONDS = 600;
    /** How long a job waits for the answer of the person. No answer means no. */
    static final Duration ANSWER_TIME = Duration.ofMinutes(5);
    private static final int READERS = 16;
    /** Readings of the page for itself: no news for a person who ends the program. */
    private static final Set<String> HOUSE = Set.of("sites", "site-show", "skills", "describe", "version");

    /** Where a job writes its events. */
    interface Sink {

        /** The identifier of the job. */
        String id();

        /** One JSON document of the command. */
        void data(String json);

        /** One line for the person: a warning or an error. */
        void note(String line);

        /** One step of the command ended. */
        void step(String step, String outcome, int done, int total);

        /**
         * Asks the person, and waits. A stop of the job and the end of {@link #ANSWER_TIME} mean no.
         *
         * @param changes the changes, as JSON objects
         * @param name the text that the person must type, or {@code null}
         * @return whether the person confirmed
         */
        boolean ask(List<Object> changes, String name);
    }

    /** What a job does. */
    @FunctionalInterface
    interface Work {

        /** Runs the command. The fields that it returns go into the last event; {@code code} is the exit code. */
        Map<String, Object> run(Sink sink, StopSignal stop);
    }

    /**
     * What the page shows of a job.
     *
     * @param operation the name of the operation
     * @param command the command line that does the same
     * @param change whether it can change a device: these jobs run one after the other
     * @param plan whether it only plans the change, and sends nothing
     * @param lines whether it gives data until it is stopped
     * @param limit the longest time that it runs
     * @param site the open site, or empty
     * @param device the device that the task is for, or {@code null}
     * @param service whether it is a service of this computer, which has nothing to do with the site
     */
    record Spec(String operation, String command, boolean change, boolean plan, boolean lines, Duration limit,
            String site, String device, boolean service) {
    }

    /** What the answer to a question did. */
    enum Answer { TAKEN, WRONG_NAME, GONE }

    private record Question(String id, List<Object> changes, String name, Instant until, CountDownLatch answered,
            AtomicBoolean yes) {
    }

    private record Event(long number, String json) {
    }

    private final class Job implements Sink {
        private final String id;
        private final Spec spec;
        private final StopSignal stop = new StopSignal();
        private final Deque<Event> events = new ArrayDeque<>();
        private final String created = clock.instant().toString();
        private String state = "queued";
        private String ended;
        /** What the person said to the change of this job: yes, no, or {@code null}. */
        private Boolean answer;
        private long chars;
        private long lost;
        private Object code;
        private Question question;
        private List<Object> files = List.of();

        Job(String id, Spec spec) {
            this.id = id;
            this.spec = spec;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public void data(String json) {
            add(this, "data", Map.of("data", new Json.Raw(json)));
        }

        @Override
        public void note(String line) {
            String text = Text.oneLine(line);
            add(this, "note", Map.of("text", text.length() > 4096 ? text.substring(0, 4096) + "…" : text));
        }

        @Override
        public void step(String step, String outcome, int done, int total) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("step", Text.oneLine(step));
            m.put("outcome", outcome == null ? null : Text.oneLine(outcome));
            m.put("done", done);
            m.put("total", total);
            add(this, "step", m);
        }

        @Override
        public boolean ask(List<Object> changes, String name) {
            return Jobs.this.ask(this, changes, name);
        }

        Map<String, Object> question() {
            if (question == null) {
                return null;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", question.id());
            m.put("changes", question.changes());
            m.put("name", question.name());
            m.put("until", question.until().toString());
            return m;
        }

        boolean ended() {
            return state.equals("ended");
        }

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("operation", spec.operation());
            m.put("command", spec.command());
            m.put("change", spec.change());
            m.put("plan", spec.plan());
            m.put("lines", spec.lines());
            m.put("site", spec.site());
            m.put("device", spec.device());
            m.put("service", spec.service());
            m.put("state", state);
            m.put("stopping", stop.requested() && !ended());
            m.put("stopped", stop.requested() && ended());
            m.put("answer", answer);
            m.put("created", created);
            m.put("ended", ended);
            m.put("lost", lost);
            m.put("code", code);
            m.put("question", question());
            m.put("files", files);
            return m;
        }
    }

    private final Clock clock;
    private final Consumer<String> trace;
    private final Consumer<String> dropped;
    private final Map<String, Job> jobs = new LinkedHashMap<>();
    private final ExecutorService readers = Executors.newFixedThreadPool(READERS, r -> thread(r, "ethip-ui-read"));
    private final ExecutorService changes = Executors.newSingleThreadExecutor(r -> thread(r, "ethip-ui-change"));
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(
            r -> thread(r, "ethip-ui-timer"));
    private long number;
    private long ids;
    private long woken;
    private boolean closed;

    /**
     * No job yet.
     *
     * @param clock the clock of the events
     * @param trace the trace lines
     * @param dropped gets the identifier of each old job that is forgotten
     */
    Jobs(Clock clock, Consumer<String> trace, Consumer<String> dropped) {
        this.clock = clock;
        this.trace = trace;
        this.dropped = dropped;
    }

    private static Thread thread(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
    }

    /**
     * Starts a job, or puts it in the queue.
     *
     * @return its identifier, or empty when a limit of jobs is reached
     */
    synchronized Optional<String> start(Spec spec, Work work) {
        List<Job> active = jobs.values().stream().filter(j -> !j.ended()).toList();
        if (closed || active.size() >= MAX_ACTIVE
                || spec.lines() && active.stream().filter(j -> j.spec.lines()).count() >= MAX_LONG) {
            return Optional.empty();
        }
        Job job = new Job("j" + ++ids, spec);
        jobs.put(job.id, job);
        add(job, "start", Map.of());
        // A plan sends nothing: it does not wait for a long change.
        (spec.change() && !spec.plan() ? changes : readers).execute(() -> run(job, work));
        return Optional.of(job.id);
    }

    private void run(Job job, Work work) {
        synchronized (this) {
            if (job.stop.requested()) {
                end(job, Map.of("code", -1, "error", "stopped before the start. Nothing was sent."));
                return;
            }
            job.state = "running";
            add(job, "run", Map.of());
        }
        var limit = timer.schedule(() -> {
            job.note("the task reached its time limit of " + job.spec.limit().toMinutes() + " min and stops.");
            job.stop.request();
        }, job.spec.limit().toMillis(), TimeUnit.MILLISECONDS);
        Map<String, Object> result = Map.of("code", 1, "error", "internal error");
        try {
            result = work.run(job, job.stop);
        } catch (RuntimeException e) {
            trace.accept("ui: " + Text.oneLine(String.valueOf(e)));
        } finally {
            // Also after an Error: a job that never ends keeps the site, the settings and the end of the page waiting.
            limit.cancel(false);
            end(job, result);
        }
    }

    private synchronized void end(Job job, Map<String, Object> result) {
        job.state = "ended";
        job.ended = clock.instant().toString();
        job.code = result.get("code");
        if (result.get("files") instanceof List<?> l) {
            job.files = List.copyOf(l);
        }
        add(job, "end", result);
        // The jobs without files go first: a report stays longer than a reading.
        drop(job, false);
        drop(job, true);
    }

    private void drop(Job last, boolean withFiles) {
        long total = jobs.values().stream().mapToLong(j -> j.chars).sum();
        for (Iterator<Job> i = jobs.values().iterator(); i.hasNext() && (jobs.size() > MAX_KEPT
                || total > MAX_CHARS);) {
            Job old = i.next();
            if (old.ended() && old != last && (withFiles || old.files.isEmpty())) {
                total -= old.chars;
                i.remove();
                dropped.accept(old.id);
            }
        }
    }

    private boolean ask(Job job, List<Object> planned, String name) {
        Question q;
        synchronized (this) {
            if (job.stop.requested()) {
                return false;
            }
            q = new Question("q" + ++ids, List.copyOf(planned), name, clock.instant().plus(ANSWER_TIME),
                    new CountDownLatch(1), new AtomicBoolean());
            job.question = q;
            add(job, "ask", Map.of("question", job.question()));
        }
        Runnable no = q.answered()::countDown;
        job.stop.listen(no);
        boolean yes = false;
        try {
            yes = q.answered().await(ANSWER_TIME.toMillis(), TimeUnit.MILLISECONDS) && q.yes().get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        job.stop.forget(no);
        synchronized (this) {
            job.question = null;
            job.answer = yes;
            add(job, "answer", Map.of("yes", yes));
        }
        return yes;
    }

    /**
     * Answers the question of a job.
     *
     * @param id the job
     * @param question the identifier of the question
     * @param yes whether the person confirmed
     * @param name the text that the person typed
     */
    synchronized Answer answer(Object id, Object question, boolean yes, Object name) {
        Job job = id instanceof String s ? jobs.get(s) : null;
        Question q = job == null ? null : job.question;
        if (q == null || !q.id().equals(question) || q.answered().getCount() == 0) {
            return Answer.GONE;
        }
        if (yes && q.name() != null && !q.name().equals(name)) {
            return Answer.WRONG_NAME;
        }
        q.yes().set(yes);
        q.answered().countDown();
        return Answer.TAKEN;
    }

    private synchronized void add(Job job, String type, Map<String, Object> fields) {
        Map<String, Object> m = new LinkedHashMap<>();
        long n = ++number;
        m.put("n", n);
        m.put("job", job.id);
        m.put("type", type);
        m.put("time", clock.instant().toString());
        m.putAll(fields);
        String json = Json.write(m, false);
        job.events.add(new Event(n, json));
        job.chars += json.length();
        while (job.events.size() > 1 && (job.events.size() > MAX_EVENTS || job.chars > MAX_JOB_CHARS)) {
            job.chars -= job.events.remove().json().length();
            job.lost++;
        }
        notifyAll();
    }

    /** The jobs that are kept, the oldest first, and the number of the last event. */
    synchronized Map<String, Object> list() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("jobs", jobs.values().stream().map(Job::json).toList());
        m.put("last", number);
        return m;
    }

    /**
     * The events after a number.
     *
     * @param after the last number that the page has
     * @param only the identifier of one job, or {@code null} for every job
     * @param wait how long to wait for the first event
     * @return the events, the number to ask for next, and the jobs
     */
    synchronized Map<String, Object> events(long after, String only, Duration wait) throws InterruptedException {
        long end = System.nanoTime() + wait.toNanos();
        List<Event> found = after(after, only);
        long wakes = woken;
        while (found.isEmpty() && !closed && wakes == woken) {
            long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
            if (left <= 0) {
                break;
            }
            wait(left);
            found = after(after, only);
        }
        List<Object> batch = new ArrayList<>();
        long chars = 0;
        long next = after;
        for (Event e : found) {
            if (!batch.isEmpty() && chars + e.json().length() > MAX_BATCH_CHARS) {
                break;
            }
            batch.add(new Json.Raw(e.json()));
            chars += e.json().length();
            next = e.number();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("events", batch);
        m.put("next", next);
        m.put("more", batch.size() < found.size());
        m.put("jobs", jobs.values().stream().map(Job::json).toList());
        return m;
    }

    private List<Event> after(long after, String only) {
        return jobs.values().stream().filter(j -> only == null || j.id.equals(only))
                .flatMap(j -> j.events.stream()).filter(e -> e.number() > after)
                .sorted(Comparator.comparingLong(Event::number)).toList();
    }

    /** Asks a job to stop. The command does its work of the end first. */
    boolean cancel(Object id) {
        Job job;
        synchronized (this) {
            job = id instanceof String s ? jobs.get(s) : null;
            if (job == null || job.ended()) {
                return false;
            }
        }
        job.stop.request();
        synchronized (this) {
            if (!job.ended()) {
                add(job, "stopping", Map.of());
            }
        }
        return true;
    }

    /** Notes what the person said to a plan that this job made. */
    synchronized void answered(String id, boolean yes) {
        Job job = jobs.get(id);
        if (job != null) {
            job.answer = yes;
            wake();
        }
    }

    /** Lets each page that waits for an event ask again: something else changed. */
    synchronized void wake() {
        woken++;
        notifyAll();
    }

    /** The jobs that wait or run, without the services of this computer. */
    synchronized List<Map<String, Object>> working() {
        return jobs.values().stream().filter(j -> !j.ended() && !j.spec.service()).map(Job::json).toList();
    }

    /** The jobs that wait or run, with the services of this computer. */
    synchronized List<Map<String, Object>> running() {
        return jobs.values().stream().filter(j -> !j.ended() && !HOUSE.contains(j.spec.operation())).map(Job::json)
                .toList();
    }

    /** Waits until no job works, or for a time. The services of this computer do not count. */
    synchronized void quiet(Duration most) throws InterruptedException {
        long end = System.nanoTime() + most.toNanos();
        long left = most.toMillis();
        while (left > 0 && !closed && !working().isEmpty()) {
            wait(Math.min(left, 200));
            left = Duration.ofNanos(end - System.nanoTime()).toMillis();
        }
    }

    /** Whether a job waits or runs. */
    synchronized boolean active() {
        return jobs.values().stream().anyMatch(j -> !j.ended());
    }

    /** Whether a job waits or runs that can change a device. */
    synchronized boolean changing() {
        return jobs.values().stream().anyMatch(j -> !j.ended() && j.spec.change() && !j.spec.plan());
    }

    /**
     * Asks every job to stop and waits, so that a confirmed change is sent and written to the audit trail in full. A
     * job in the queue does not start.
     */
    @Override
    public void close() {
        List<Job> all;
        synchronized (this) {
            closed = true;
            all = List.copyOf(jobs.values());
            notifyAll();
        }
        all.forEach(j -> j.stop.request());
        readers.shutdown();
        changes.shutdown();
        timer.shutdownNow();
        try {
            if (!changes.awaitTermination(CHANGE_WAIT_SECONDS, TimeUnit.SECONDS)
                    || !readers.awaitTermination(STOP_WAIT_SECONDS, TimeUnit.SECONDS)) {
                trace.accept("ui: a job did not end: interrupted");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            changes.shutdownNow();
            readers.shutdownNow();
        }
    }
}
