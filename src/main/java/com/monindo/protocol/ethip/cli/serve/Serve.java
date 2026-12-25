package com.monindo.protocol.ethip.cli.serve;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.http.HttpFetch;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.json.JsonException;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.diagnostics.DiagnosticEvent;
import com.monindo.protocol.ethip.server.AssemblyObject;
import com.monindo.protocol.ethip.server.EthipServer;
import com.monindo.protocol.ethip.server.IpNetwork;
import com.monindo.protocol.ethip.server.WritePolicy;
import com.monindo.protocol.ethip.server.WriteRequest;
import com.monindo.protocol.ethip.server.logix.TagStore;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** A device of a {@code serve} configuration: the server, its sources and the writes that it accepts. */
public final class Serve implements AutoCloseable {

    /** Where the messages of a run go. */
    public record Sinks(Consumer<String> log, Consumer<String> warning, Consumer<DiagnosticEvent> events,
            Consumer<Map<String, Object>> audit) {
    }

    private final ServeConfig config;
    private final Sinks sinks;
    private final boolean readOnly;
    private final Map<String, String> environment;
    private final TagStore tags = new TagStore();
    private final Map<Integer, AssemblyObject> assemblies = new LinkedHashMap<>();
    private final Map<String, ServeConfig.Item> byName = new LinkedHashMap<>();
    private final Map<String, Boolean> up = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> failures = new ConcurrentHashMap<>();
    private final AtomicLong accepted = new AtomicLong();
    private final AtomicLong refused = new AtomicLong();
    private final Semaphore scripts = new Semaphore(Limits.MAX_WRITE_SCRIPTS);
    private final List<Thread> threads = new ArrayList<>();
    private final HttpFetch http = new HttpFetch(Duration.ofSeconds(5));
    private EthipServer server;
    private StdinLines input;
    private volatile boolean closed;
    /** The state file belongs to the next device of the run. Guarded by this. */
    private boolean kept;

    /**
     * A device that does not listen yet.
     *
     * @param config the configuration
     * @param environment the environment variables of the run; scripts get only {@code PATH}, {@code HOME} and
     *        {@code LANG} of them
     * @param readOnly whether every write is refused
     * @param sinks where messages go
     */
    public Serve(ServeConfig config, Map<String, String> environment, boolean readOnly, Sinks sinks) {
        this.config = config;
        this.sinks = sinks;
        this.readOnly = readOnly;
        Map<String, String> env = new LinkedHashMap<>();
        for (String name : List.of("PATH", "HOME", "LANG", "SystemRoot")) {
            String value = environment.get(name);
            if (value != null) {
                env.put(name, value);
            }
        }
        this.environment = env;
        for (ServeConfig.Item item : config.items()) {
            byName.put(item.name(), item);
            if (item.assembly()) {
                assemblies.put(item.instance(), new AssemblyObject(item.instance(), item.count()));
            } else if (item.count() > 1) {
                tags.define(item.name(), item.type(), item.count());
            } else {
                tags.define(item.name(), item.type());
            }
            item.statusTag().ifPresent(s -> tags.define(s, CipType.BOOL));
            if (item.source().filter(ServeConfig.Source.Static.class::isInstance).isPresent()
                    && !sample(item, 0, null)) {
                throw new CliException(ExitCode.USAGE, item.name() + ": the static value does not fit the item");
            }
        }
    }

    /**
     * Restores the kept writes, listens, and starts the sources.
     *
     * @param stdin standard input, for {@code stdin} sources; the devices of one run share it
     * @throws java.io.UncheckedIOException if the address cannot be used
     */
    public void start(StdinLines stdin) {
        restore();
        WritePolicy.Builder policy = WritePolicy.builder();
        boolean writes = !readOnly && !config.allowFrom().isEmpty();
        long longest = 0;
        for (ServeConfig.Item item : config.items()) {
            if (writes && item.writable()) {
                if (item.assembly()) {
                    policy.allowAssembly(item.instance());
                } else {
                    policy.allowTag(item.name());
                }
            }
            longest = Math.max(longest, item.onWrite().map(w -> w.timeout().toMillis()).orElse(0L));
        }
        EthipServer.Builder b = EthipServer.builder().bindAddress(config.bind()).identity(config.identity())
                .tags(tags).policy(policy.build()).writeHandler(this::write)
                .ignoreDataAfterTagWrite(config.acceptExtraData())
                .writeHandlerTimeout(Duration.ofMillis(Math.max(10_000, Math.min(60_000, longest + 2_000))))
                .onTagWrite(t -> save()).onAssemblyWrite(a -> save()).diagnostics(sinks.events()::accept);
        assemblies.values().forEach(b::assembly);
        server = b.build();
        server.start();
        boolean lines = false;
        for (ServeConfig.Item item : config.items()) {
            Optional<ServeConfig.Source> source = item.source();
            if (source.isEmpty()) {
                continue;
            }
            lines |= source.get() instanceof ServeConfig.Source.Stdin;
            source.get().every().ifPresent(period -> thread("ethip-serve-source", () -> poll(item, period)));
        }
        if (lines) {
            input = stdin;
            stdin.attach(this);
        }
    }

    /** The address that the device listens on. */
    public InetSocketAddress address() {
        return server.address();
    }

    /** The number of tags, without the status tags. */
    public int tagCount() {
        return (int) config.items().stream().filter(i -> !i.assembly()).count();
    }

    /** The number of assemblies. */
    public int assemblyCount() {
        return assemblies.size();
    }

    @Override
    public void close() {
        closed = true;
        if (input != null) {
            input.detach(this);
        }
        threads.forEach(Thread::interrupt);
        if (server != null) {
            server.close();
        }
        keepLastWrites();
        for (Thread t : threads) {
            try {
                t.join(1_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void thread(String name, Runnable run) {
        threads.add(Thread.ofVirtual().name(name).start(run));
    }

    // ---- sources

    private void poll(ServeConfig.Item item, Duration period) {
        RandomGenerator random = new SplittableRandom(item.name().hashCode());
        for (long n = 0; !closed; n++) {
            sample(item, n, random);
            try {
                TimeUnit.NANOSECONDS.sleep(period.toNanos());
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Runs each source once, for {@code --check}; returns the names of those that failed. */
    public List<String> check() {
        List<String> failed = new ArrayList<>();
        for (ServeConfig.Item item : config.items()) {
            if (item.source().filter(s -> !(s instanceof ServeConfig.Source.Stdin)).isPresent()
                    && !sample(item, 0, new SplittableRandom(0))) {
                failed.add(item.name());
            }
        }
        return failed;
    }

    /** Takes one value of a source and stores it; a failure keeps the last value. */
    private boolean sample(ServeConfig.Item item, long n, RandomGenerator random) {
        try {
            CipData data = switch (item.source().orElseThrow()) {
                case ServeConfig.Source.Static s -> item.assembly() ? hex(item, String.join("", s.values()))
                        : Signals.encode(item.type(), item.count(), s.values());
                case ServeConfig.Source.Exec e -> exec(item, e);
                case ServeConfig.Source.FileRead f -> file(item, f.file());
                case ServeConfig.Source.Http h -> http(item, h);
                case ServeConfig.Source.Generated g -> Signals.encode(item.type(), item.count(),
                        java.util.Collections.nCopies(item.count(), Signals.generate(g, item.type(), n, random)));
                case ServeConfig.Source.Stdin s -> throw new IllegalStateException("stdin is not polled");
            };
            store(item, data);
            status(item, true, "");
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (IOException | IllegalArgumentException e) {
            status(item, false, e instanceof IOException io ? SecureFiles.reason(io) : e.getMessage());
            return false;
        } catch (RuntimeException e) {
            // The source must show as failed and run again, not keep its last value in silence.
            status(item, false, "internal error: " + e);
            return false;
        }
    }

    private CipData exec(ServeConfig.Item item, ServeConfig.Source.Exec e) throws IOException, InterruptedException {
        Scripts.Result r = Scripts.run(e.argv(), environment, new byte[0], e.timeout(), Limits.MAX_SOURCE_BYTES);
        if (!r.ok()) {
            throw new IOException(r.why(e.timeout(), Limits.MAX_SOURCE_BYTES));
        }
        return text(item, r.text());
    }

    private static CipData file(ServeConfig.Item item, Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > Limits.MAX_SOURCE_BYTES) {
            throw new IOException("not a file of at most " + Limits.MAX_SOURCE_BYTES + " bytes");
        }
        byte[] bytes = Files.readAllBytes(file);
        if (item.assembly()) {
            return sized(item, CipData.of(bytes));
        }
        return text(item, new String(bytes, StandardCharsets.UTF_8));
    }

    private CipData http(ServeConfig.Item item, ServeConfig.Source.Http h) throws IOException, InterruptedException {
        HttpFetch.Answer a = http.get(h.uri(), h.timeout(), Limits.MAX_SOURCE_BYTES);
        if (!a.ok()) {
            throw new IOException(a.timedOut() ? "no answer in time" : a.overLimit() ? "the answer is too large"
                    : a.status() < 0 ? a.failure() : "HTTP status " + a.status());
        }
        if (h.pointer().isEmpty()) {
            return text(item, a.text());
        }
        Object found;
        try {
            found = JsonPointer.get(JsonReader.read(a.text()), h.pointer().get())
                    .orElseThrow(() -> new IOException("nothing at the JSON pointer " + h.pointer().get()));
        } catch (JsonException e) {
            throw new IOException("the answer is not JSON");
        }
        return item.assembly() ? hex(item, String.valueOf(found))
                : Signals.encode(item.type(), item.count(), texts(found));
    }

    /** The values of a JSON value: a number, a boolean, a text, or a list of them. */
    static List<String> texts(Object json) {
        List<?> list = json instanceof List<?> l ? l : List.of(json);
        List<String> out = new ArrayList<>(list.size());
        for (Object o : list) {
            out.add(o instanceof BigDecimal d ? d.stripTrailingZeros().toPlainString() : String.valueOf(o));
        }
        return out;
    }

    private static CipData text(ServeConfig.Item item, String text) {
        String t = text.strip();
        return item.assembly() ? hex(item, t)
                : Signals.encode(item.type(), item.count(), List.of(t.split("[\\s,]+")));
    }

    private static CipData hex(ServeConfig.Item item, String text) {
        try {
            return sized(item, Values.hex(text));
        } catch (CliException e) {
            throw new IllegalArgumentException("not hexadecimal text");
        }
    }

    private static CipData sized(ServeConfig.Item item, CipData data) {
        if (data.length() != item.size()) {
            throw new IllegalArgumentException("expected " + item.size() + " octets, got " + data.length());
        }
        return data;
    }

    private void store(ServeConfig.Item item, CipData data) {
        if (item.assembly()) {
            assemblies.get(item.instance()).data(data);
        } else {
            tags.set(item.name(), Signals.decode(item.type(), data));
        }
    }

    private CipData current(ServeConfig.Item item) {
        return item.assembly() ? assemblies.get(item.instance()).data() : tags.read(item.name(), 0, item.size());
    }

    private void status(ServeConfig.Item item, boolean ok, String why) {
        if (!ok) {
            failures.computeIfAbsent(item.name(), k -> new AtomicLong()).incrementAndGet();
        }
        Boolean before = up.put(item.name(), ok);
        item.statusTag().ifPresent(s -> tags.set(s, TagValue.of(new com.monindo.protocol.ethip.CipValue.Bool(ok))));
        // A change of state is reported once, not at each period.
        if (!ok && !Boolean.FALSE.equals(before)) {
            sinks.warning().accept(Text.oneLine(item.name() + ": the source failed: " + why));
        } else if (ok && Boolean.FALSE.equals(before)) {
            sinks.log().accept(Text.oneLine(item.name() + ": the source works again"));
        }
    }

    /** Standard input cannot be read any more. */
    void inputFailed(IOException e) {
        sinks.warning().accept("standard input: " + SecureFiles.reason(e));
    }

    /** One JSON line: {@code {"tag":"Name","value":1}} or {@code {"assembly":100,"value":"0a0b"}}. */
    void accept(String line) {
        if (line.isBlank()) {
            return;
        }
        try {
            if (line.length() > Limits.MAX_SOURCE_BYTES) {
                throw new IllegalArgumentException("the line is too long");
            }
            Map<String, Object> m = JsonReader.readObject(line);
            String name = m.get("tag") instanceof String s ? s : "assembly/" + m.get("assembly");
            ServeConfig.Item item = byName.get(name);
            Object value = m.get("value");
            if (item == null || value == null
                    || !item.source().filter(ServeConfig.Source.Stdin.class::isInstance).isPresent()) {
                throw new IllegalArgumentException("no stdin source is named " + name + ", or 'value' is missing");
            }
            store(item, item.assembly() ? hex(item, String.valueOf(value))
                    : Signals.encode(item.type(), item.count(), texts(value)));
            status(item, true, "");
        } catch (JsonException | IllegalArgumentException e) {
            sinks.warning().accept(Text.oneLine("standard input: " + e.getMessage()));
        } catch (RuntimeException e) {
            sinks.warning().accept(Text.oneLine("standard input: internal error: " + e));
        }
    }

    // ---- writes

    private CompletionStage<Boolean> write(WriteRequest request) {
        String name = switch (request) {
            case WriteRequest.Tag t -> t.name();
            case WriteRequest.Assembly a -> "assembly/" + a.instance();
        };
        String peer = request.peer().getAddress().getHostAddress();
        ServeConfig.Item item = byName.get(name);
        if (item == null || !item.writable() || config.allowFrom().stream()
                .noneMatch(n -> n.contains(request.peer().getAddress()))) {
            return done(peer, name, null, "refused: the address is not in writes.allow-from", false);
        }
        byte[] value = current(item).bytes();
        byte[] data = request.data().bytes();
        int offset = request instanceof WriteRequest.Tag t ? t.offset() : 0;
        System.arraycopy(data, 0, value, offset, data.length);
        CipData full = CipData.of(value);
        Object shown = item.assembly() ? full.hex() : Values.json(Signals.decode(item.type(), full));
        if (item.onWrite().isEmpty()) {
            return done(peer, name, shown, "accepted", true);
        }
        if (!scripts.tryAcquire()) {
            return done(peer, name, shown, "refused: too many on-write programs run", false);
        }
        CompletableFuture<Boolean> answer = new CompletableFuture<>();
        Thread.ofVirtual().name("ethip-serve-write").start(() -> {
            try {
                answer.complete(onWrite(item, item.onWrite().get(), peer, shown).join());
            } catch (RuntimeException e) {
                answer.completeExceptionally(e);
            } finally {
                scripts.release();
            }
        });
        return answer;
    }

    private CompletableFuture<Boolean> onWrite(ServeConfig.Item item, ServeConfig.OnWrite on, String peer,
            Object value) {
        Map<String, String> env = new LinkedHashMap<>(environment);
        String text = value instanceof List<?> l
                ? String.join(" ", l.stream().map(String::valueOf).toList()) : String.valueOf(value);
        env.put("ETHIP_TAG", item.name());
        env.put("ETHIP_VALUE", text);
        env.put("ETHIP_SOURCE", peer);
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("schema", "ethip-cli/serve-write/1");
        input.put("tag", item.name());
        input.put("value", value);
        input.put("source", peer);
        String why;
        try {
            Scripts.Result r = Scripts.run(on.argv(), env,
                    (Json.write(input, false) + "\n").getBytes(StandardCharsets.UTF_8), on.timeout(),
                    Limits.MAX_SOURCE_BYTES);
            why = r.ok() ? "" : r.why(on.timeout(), Limits.MAX_SOURCE_BYTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            why = "interrupted";
        }
        if (why.isEmpty()) {
            return done(peer, item.name(), value, "accepted", true);
        }
        sinks.warning().accept(Text.oneLine(item.name() + ": on-write failed: " + why));
        return done(peer, item.name(), value,
                on.revert() ? "refused: on-write failed" : "accepted: on-write failed", !on.revert());
    }

    private CompletableFuture<Boolean> done(String peer, String name, Object value, String result, boolean accept) {
        (accept ? accepted : refused).incrementAndGet();
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("via", "serve");
        line.put("device", peer);
        line.put("service", "write-received");
        line.put("target", name);
        line.put("sent", value);
        line.put("result", result);
        sinks.audit().accept(line);
        sinks.log().accept(Text.oneLine("write of " + name + " from " + peer + ": " + result));
        return CompletableFuture.completedFuture(accept);
    }

    // ---- kept writes

    /**
     * Saves the writes whose notification still waits, once the server takes no more. A notification that runs later
     * must not write the file: after a reload, another device uses it.
     */
    private synchronized void keepLastWrites() {
        if (accepted.get() > 0) {
            save();
        }
        kept = true;
    }

    private synchronized void save() {
        if (kept || config.stateDir().isEmpty()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (ServeConfig.Item item : config.items()) {
            if (item.writable()) {
                values.put(item.name(), current(item).hex());
            }
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("schema", "ethip-cli/serve-state/1");
        doc.put("values", values);
        try {
            SecureFiles.write(stateFile(), Json.write(doc, true) + "\n");
        } catch (IOException e) {
            sinks.warning().accept("the state file cannot be written: " + SecureFiles.reason(e));
        }
    }

    private Path stateFile() {
        return config.stateDir().orElseThrow().resolve("values.json");
    }

    private void restore() {
        if (config.stateDir().isEmpty() || !Files.exists(stateFile())) {
            return;
        }
        try {
            Object values = JsonReader.readObject(SecureFiles.read(stateFile(), Limits.FILE_BYTES)).get("values");
            if (values instanceof Map<?, ?> m) {
                // All values are read before one is used: a damaged file changes nothing.
                Map<ServeConfig.Item, CipData> kept = new LinkedHashMap<>();
                m.forEach((name, hex) -> {
                    ServeConfig.Item item = byName.get(String.valueOf(name));
                    if (item != null && item.writable() && String.valueOf(hex).length() == 2 * item.size()) {
                        kept.put(item, Values.hex(String.valueOf(hex)));
                    }
                });
                kept.forEach(this::store);
            }
        } catch (IOException | JsonException | CliException | IllegalArgumentException e) {
            sinks.warning().accept("the state file cannot be read; the configured values are used");
        }
    }

    /** The metrics, in the Prometheus text format. */
    public String metrics() {
        StringBuilder sb = new StringBuilder();
        sb.append("# TYPE ethip_serve_writes_total counter\n");
        sb.append("ethip_serve_writes_total{result=\"accepted\"} ").append(accepted.get()).append('\n');
        sb.append("ethip_serve_writes_total{result=\"refused\"} ").append(refused.get()).append('\n');
        sb.append("# TYPE ethip_serve_source_up gauge\n");
        up.forEach((name, ok) -> sb.append("ethip_serve_source_up{name=\"").append(label(name)).append("\"} ")
                .append(ok ? 1 : 0).append('\n'));
        sb.append("# TYPE ethip_serve_source_failures_total counter\n");
        failures.forEach((name, n) -> sb.append("ethip_serve_source_failures_total{name=\"").append(label(name))
                .append("\"} ").append(n.get()).append('\n'));
        sb.append("# TYPE ethip_serve_events_total counter\n");
        server.statistics().counts().forEach((type, n) -> sb.append("ethip_serve_events_total{type=\"").append(type)
                .append("\"} ").append(n).append('\n'));
        return sb.toString();
    }

    private static String label(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** The networks that may write, for the start message. */
    public List<IpNetwork> writers() {
        return readOnly ? List.of() : config.allowFrom();
    }
}
