package com.monindo.protocol.ethip.cli.ui;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Progress;
import com.monindo.protocol.ethip.cli.StopSignal;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.http.RequestTimeout;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.json.JsonException;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import com.monindo.protocol.ethip.cli.output.Capture;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.cli.safety.Change;
import com.monindo.protocol.ethip.cli.safety.Confirmer;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Writer;
import java.net.Inet6Address;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The HTTP server of {@code ethip ui}: the page and its API, on a loopback address only.
 *
 * <p>The address of the start holds two keys. The first one goes into a strict cookie, which each request needs.
 * Browsers send a cookie to every port of an address, so another server of this computer can get it: the page keeps
 * the second key for itself and sends it in a header, which each API request needs. The server refuses a request
 * whose {@code Host} is not its own address (DNS rebinding) and an API request that another site sends.
 *
 * <p>An API request starts a job, which runs one command of the CLI: a read with {@code --read-only}; a write in two
 * steps, a plan that the person confirms in the page, then the send of that plan only. Thread-safe.
 */
public final class UiServer implements AutoCloseable {

    /** The most octets of the body of a request. */
    public static final int MAX_BODY = 64 * 1024;
    /** The most plans that wait for the confirmation of the person. */
    public static final int MAX_PLANS = 16;
    /** How long a plan stays valid. */
    public static final Duration PLAN_TTL = Duration.ofMinutes(5);
    /** The start of the name of the session cookie; the port follows, so that two runs do not share it. */
    public static final String COOKIE = "ethip-ui-";
    /** The header with the key that the page keeps for itself. */
    public static final String KEY_HEADER = "X-Ethip-Key";
    /** The most requests that wait for events at the same time. */
    static final int MAX_WAITING = 12;
    /** The most characters of the error output of one job. */
    static final int MAX_ERROR = 8192;
    private static final int THREADS = 24;
    private static final Duration WAIT = Duration.ofSeconds(20);
    private static final String WRONG_NAME = "type the name of the device as the question shows it. Nothing was sent.";
    /** A report of values that are not back. A quote in a text of the device is escaped, so it cannot match. */
    private static final Pattern NOT_RESTORED = Pattern.compile("\"notRestored\"\\s*:\\s*\\[\\s*\\{");
    private static final String THIRD_PARTY = "third-party/";

    private static final SecureRandom RANDOM = new SecureRandom();
    /** The files of the page. The brand file is JSON, and the page gets it as a module. */
    static final List<String> FILES = List.of("app.css", "start.js", "app.js", "api.js", "device-checks.js",
            "device-files.js", "device-io.js", "device-objects.js", "device-tags.js", "help.js", "icons.js", "parts.js",
            "settings-agents.js", "settings-profiles.js", "settings-reference.js", "state.js", "view-about.js",
            "view-changes.js", "view-checkout.js", "view-compare.js", "view-device.js", "view-settings.js",
            "view-simulate.js", "view-site.js", "view-watch.js", "work.js",
            THIRD_PARTY + "vue.runtime.global.prod.js", THIRD_PARTY + "vuetify.min.js",
            THIRD_PARTY + "vuetify.min.css");

    /**
     * One run of a command.
     *
     * @param globals the global options
     * @param args the words of the command and its arguments
     * @param confirmer the answer to the confirmation of a change
     * @param stop stops the command
     * @param progress gets the steps of a long command
     * @param directory the working directory, or {@code null} for the one of the process
     */
    public record Run(List<String> globals, List<String> args, Confirmer confirmer, StopSignal stop,
            Progress progress, Path directory) {

        /** Copies the lists. */
        public Run {
            globals = List.copyOf(globals);
            args = List.copyOf(args);
        }
    }

    /** Runs the commands, with the settings of the session. */
    public interface Runner {

        /**
         * Runs one command.
         *
         * @param run the command and what it gets
         * @param out gets the standard output
         * @param err gets the error output
         * @return the exit code
         */
        int run(Run run, Writer out, Writer err);

        /** Whether a site profile exists and refuses changes, or cannot be read. */
        boolean locked(String site);

        /**
         * Checks the settings of the session, without a request to a device.
         *
         * @return what the page shows of them
         * @throws CliException if a setting is not valid
         */
        Info check(Settings settings);
    }

    /**
     * What the page shows of the run.
     *
     * @param site the site profile, or {@code null}
     * @param broadcast the broadcast address of the settings or of the site, or {@code null}
     * @param originator whether the run has an originator identity
     * @param readOnly why the changes are refused, or {@code null} when they are allowed
     * @param version the version of the CLI
     */
    public record Info(String site, String broadcast, boolean originator, String readOnly, String version) {
    }

    /**
     * What one run of {@code ui} gives to the page.
     *
     * @param clock the clock of the plans and the jobs
     * @param trace the trace lines
     * @param opened runs each time a browser gives the key of the address
     * @param state the directory for the files of the session
     * @param configurations the {@code serve} configurations that the person named: the page runs no other one
     */
    public record Session(Clock clock, Consumer<String> trace, Runnable opened, Path state,
            List<String> configurations) {

        /** Copies the list. */
        public Session {
            configurations = List.copyOf(configurations);
        }
    }

    private record Plan(Operations.Operation operation, Operations.Call call, List<Change> changes,
            Optional<String> name, boolean verbose, Instant expires) {
    }

    private final HttpServer http;
    private final ExecutorService executor;
    private final Runner runner;
    private final Clock clock;
    private final Consumer<String> trace;
    private final Runnable opened;
    private final Jobs jobs;
    private final SessionFiles files;
    private final List<String> configurations;
    private final String token = HexFormat.of().formatHex(random(32));
    private final String key = HexFormat.of().formatHex(random(32));
    private final String cookie;
    private final String self;
    private final Set<String> hosts;
    private final Set<String> origins;
    private final Map<String, byte[]> content = new LinkedHashMap<>();
    private final Map<String, Object> brand;
    private final Map<String, Plan> plans = new ConcurrentHashMap<>();
    private final Semaphore waiting = new Semaphore(MAX_WAITING);
    /** Guards the settings, and the start of a job with them. */
    private final Object lock = new Object();
    private Settings settings;
    private Info info;

    private UiServer(HttpServer http, ExecutorService executor, Runner runner, Settings settings, Session session)
            throws IOException {
        this.http = http;
        this.executor = executor;
        this.runner = runner;
        this.settings = settings;
        this.info = runner.check(settings);
        this.clock = session.clock();
        this.trace = session.trace();
        this.opened = session.opened();
        this.files = new SessionFiles(session.state());
        this.configurations = List.copyOf(session.configurations());
        int port = http.getAddress().getPort();
        this.cookie = COOKIE + port;
        this.self = http.getAddress().getAddress() instanceof Inet6Address
                ? "[" + http.getAddress().getAddress().getHostAddress() + "]"
                : http.getAddress().getAddress().getHostAddress();
        this.hosts = Set.of(self + ":" + port, "localhost:" + port);
        this.origins = Set.of("http://" + self + ":" + port, "http://localhost:" + port);
        for (String f : FILES) {
            content.put("/" + f, file(f));
        }
        String brandText = new String(file("brand.json"), StandardCharsets.UTF_8);
        content.put("/brand.js", ("export default " + brandText.strip() + ";\n").getBytes(StandardCharsets.UTF_8));
        content.put("index.html", file("index.html"));
        content.put("start.html", file("start.html"));
        content.put("error.html", file("error.html"));
        try {
            this.brand = JsonReader.readObject(brandText);
        } catch (JsonException e) {
            throw new IOException("the brand file of the page is not JSON", e);
        }
        content.put("/icon.svg", new String(file("icon.svg"), StandardCharsets.UTF_8).replace("{{accent}}",
                String.valueOf(((Map<?, ?>) brand.get("light")).get("primary"))).getBytes(StandardCharsets.UTF_8));
        this.jobs = new Jobs(clock, trace, files::drop);
    }

    private static byte[] file(String name) throws IOException {
        try (InputStream in = UiServer.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("the file " + name + " of the page is missing from the jar");
            }
            return in.readAllBytes();
        }
    }

    /**
     * Starts the server.
     *
     * @param listen a loopback address and a TCP port, 0 for a free port
     * @param runner runs the commands
     * @param settings the settings of the session
     * @param session what the run gives to the page
     * @return the server, which runs
     * @throws IOException if the port cannot be opened
     * @throws CliException if a setting is not valid
     * @throws IllegalArgumentException if the address is not a loopback address
     */
    public static UiServer start(InetSocketAddress listen, Runner runner, Settings settings, Session session)
            throws IOException {
        if (!listen.getAddress().isLoopbackAddress()) {
            throw new IllegalArgumentException("the page listens on a loopback address only");
        }
        RequestTimeout.apply();
        HttpServer http = HttpServer.create(listen, 16);
        ExecutorService executor = Executors.newFixedThreadPool(THREADS, r -> {
            Thread th = new Thread(r, "ethip-ui");
            th.setDaemon(true);
            return th;
        });
        UiServer server;
        try {
            server = new UiServer(http, executor, runner, settings, session);
        } catch (IOException | CliException e) {
            executor.shutdownNow();
            http.stop(0);
            throw e;
        }
        http.createContext("/", server::handle);
        http.setExecutor(executor);
        http.start();
        return server;
    }

    /** The address to open in the browser, with the two keys of the session. A browser never sends the second one. */
    public URI url() {
        return URI.create("http://" + self + ":" + http.getAddress().getPort() + "/?token=" + token + "#key=" + key);
    }

    /** The address and port where the server listens. */
    public InetSocketAddress address() {
        return http.getAddress();
    }

    /** What the page shows of the run now. */
    public Info info() {
        synchronized (lock) {
            return info;
        }
    }

    /**
     * Stops the server: it asks every job to stop and lets the jobs end, so that a confirmed change is sent and
     * written to the audit trail in full, and a value goes back. Then it deletes the files of the session.
     */
    @Override
    public void close() {
        jobs.close();
        files.close();
        http.stop(0);
        executor.shutdownNow();
    }

    /** Whether a job runs that can change a device: the end waits for it. */
    public boolean changing() {
        return jobs.changing();
    }

    /** The directories of the reports that a person still needs. They stay after {@link #close()}. */
    public List<Path> kept() {
        return files.kept();
    }

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            try {
                answer(ex);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException e) {
                // Before the exchange closes, so that the page gets the status.
                trace.accept("ui: " + Text.oneLine(String.valueOf(e)));
                internalError(ex);
            }
        }
    }

    private void answer(HttpExchange ex) throws IOException, InterruptedException {
        String nonce = Base64.getEncoder().encodeToString(random(16));
        Headers h = ex.getResponseHeaders();
        h.set("Content-Security-Policy", policy(null));
        h.set("X-Content-Type-Options", "nosniff");
        h.set("X-Frame-Options", "DENY");
        h.set("Referrer-Policy", "no-referrer");
        h.set("Cache-Control", "no-store");
        h.set("Cross-Origin-Opener-Policy", "same-origin");
        h.set("Cross-Origin-Resource-Policy", "same-origin");
        String host = ex.getRequestHeaders().getFirst("Host");
        if (host == null || !hosts.contains(host)) {
            error(ex, 421, nonce, "This server answers only at its own address.");
            return;
        }
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getRawPath();
        String query = ex.getRequestURI().getRawQuery();
        if (method.equals("GET") && path.equals("/") && query != null && query.startsWith("token=")) {
            if (!same(query.substring("token=".length()), token)) {
                error(ex, 401, nonce, "The key in the address is not valid. Open the address that ethip ui printed. "
                        + "Each run has a new address.");
                return;
            }
            // Not a redirect: after a redirect from another place, a browser does not send a strict cookie.
            h.set("Set-Cookie", cookie + "=" + token + "; Path=/; HttpOnly; SameSite=Strict");
            page(ex, 200, "start.html", nonce, "");
            opened.run();
            return;
        }
        if (!authenticated(ex)) {
            error(ex, 401, nonce, "This page needs the key of its session. Open the address that ethip ui printed.");
            return;
        }
        if (path.startsWith("/api/")) {
            api(ex, method, path, query);
        } else if (!method.equals("GET")) {
            h.set("Allow", "GET");
            error(ex, 405, nonce, "This request is not possible here.");
        } else if (path.equals("/") && query == null) {
            page(ex, 200, "index.html", nonce, "");
        } else if (query == null && path.length() > 1 && content.containsKey(path)) {
            send(ex, 200, path.endsWith(".css") ? "text/css; charset=utf-8" : path.endsWith(".svg") ? "image/svg+xml"
                    : "text/javascript; charset=utf-8", content.get(path));
        } else {
            error(ex, 404, nonce, "There is no such page.");
        }
    }

    /** The content policy. Only a page with its own style element has a nonce, a new one each time. */
    private static String policy(String nonce) {
        return "default-src 'none'; script-src 'self'; style-src 'self'" + (nonce == null ? "" : " 'nonce-" + nonce
                + "'") + "; img-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; "
                + "form-action 'none'";
    }

    private void page(HttpExchange ex, int status, String file, String nonce, String message) throws IOException {
        ex.getResponseHeaders().set("Content-Security-Policy", policy(nonce));
        String text = new String(content.get(file), StandardCharsets.UTF_8).replace("{{nonce}}", nonce)
                .replace("{{maker}}", String.valueOf(brand.get("maker")))
                .replace("{{tool}}", String.valueOf(brand.get("tool"))).replace("{{message}}", message);
        send(ex, status, "text/html; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    }

    /** A page that needs no key and loads nothing. The message is a text of this class. */
    private void error(HttpExchange ex, int status, String nonce, String message) throws IOException {
        page(ex, status, "error.html", nonce, message);
    }

    private void api(HttpExchange ex, String method, String path, String query)
            throws IOException, InterruptedException {
        Headers in = ex.getRequestHeaders();
        String site = in.getFirst("Sec-Fetch-Site");
        String given = in.getFirst(KEY_HEADER);
        if (site != null && !site.equals("same-origin")) {
            json(ex, 403, Map.of("error", "requests of another site are refused"));
        } else if (given == null || !same(given, key)) {
            json(ex, 403, Map.of("error", "this page has no key: open the address that ethip ui printed"));
        } else if (method.equals("GET")) {
            get(ex, path, query);
        } else if (method.equals("POST")) {
            post(ex, path);
        } else {
            ex.getResponseHeaders().set("Allow", "GET, POST");
            json(ex, 405, Map.of("error", "method not allowed"));
        }
    }

    private void get(HttpExchange ex, String path, String query) throws IOException, InterruptedException {
        switch (path) {
            case "/api/info" -> json(ex, 200, state());
            case "/api/jobs" -> json(ex, 200, jobs.list());
            case "/api/events" -> events(ex, query == null ? "" : query);
            case "/api/file" -> file(ex, query == null ? "" : query);
            case "/api/archive" -> archive(ex, query == null ? "" : query);
            default -> json(ex, 404, Map.of("error", "not found"));
        }
    }

    private static Optional<String> parameter(String query, String name) {
        for (String p : query.split("&")) {
            if (p.startsWith(name + "=")) {
                return Optional.of(URLDecoder.decode(p.substring(name.length() + 1), StandardCharsets.UTF_8));
            }
        }
        return Optional.empty();
    }

    /** One file of the session, as a download. */
    private void file(HttpExchange ex, String query) throws IOException {
        Optional<SessionFiles.Entry> e = parameter(query, "id").flatMap(files::find);
        if (e.isEmpty()) {
            json(ex, 404, Map.of("error", "the file is gone"));
            return;
        }
        attachment(ex, e.get().name());
        send(ex, 200, "application/octet-stream", Files.readAllBytes(e.get().path()));
    }

    /** Every file of one job, as a ZIP archive. */
    private void archive(HttpExchange ex, String query) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        files.archive(parameter(query, "job").orElse(""), out);
        attachment(ex, "files.zip");
        send(ex, 200, "application/zip", out.toByteArray());
    }

    private static void attachment(HttpExchange ex, String name) {
        ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + name + "\"");
    }

    /** Takes a file of the browser: the body is its content. */
    private void upload(HttpExchange ex) throws IOException {
        String query = ex.getRequestURI().getRawQuery();
        try {
            Optional<SessionFiles.Entry> e = files.upload(parameter(query == null ? "" : query, "name").orElse(null),
                    ex.getRequestBody());
            if (e.isEmpty()) {
                json(ex, 413, Map.of("error", "the file is over " + (SessionFiles.MAX_UPLOAD >> 20) + " MiB"));
            } else {
                json(ex, 200, e.get().json());
            }
        } catch (IllegalArgumentException e) {
            json(ex, 400, Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    /** {@code after=N} waits for the events of every job; {@code job=ID} gives those of one job at once. */
    private void events(HttpExchange ex, String query) throws IOException, InterruptedException {
        long after = 0;
        String job = null;
        try {
            for (String p : query.split("&")) {
                if (p.startsWith("after=")) {
                    after = Long.parseLong(p.substring("after=".length()));
                } else if (p.startsWith("job=")) {
                    job = p.substring("job=".length());
                }
            }
        } catch (NumberFormatException e) {
            json(ex, 400, Map.of("error", "after is a number"));
            return;
        }
        if (job != null) {
            json(ex, 200, jobs.events(after, job, Duration.ZERO));
            return;
        }
        if (!waiting.tryAcquire()) {
            json(ex, 429, Map.of("error", MAX_WAITING + " pages are open already: close one"));
            return;
        }
        try {
            json(ex, 200, jobs.events(after, null, WAIT));
        } finally {
            waiting.release();
        }
    }

    /** A request that starts something: it must come from this page. */
    private void post(HttpExchange ex, String path) throws IOException {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin == null || !origins.contains(origin)) {
            json(ex, 403, Map.of("error", "requests of another site are refused"));
            return;
        }
        String type = ex.getRequestHeaders().getFirst("Content-Type");
        if (path.equals("/api/upload") && "application/octet-stream".equals(type)) {
            upload(ex);
            return;
        }
        if (type == null || !type.startsWith("application/json")) {
            json(ex, 415, Map.of("error", "send JSON"));
            return;
        }
        byte[] body = ex.getRequestBody().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            json(ex, 413, Map.of("error", "the request is over " + MAX_BODY + " octets"));
            return;
        }
        Map<String, Object> request;
        try {
            request = JsonReader.readObject(new String(body, StandardCharsets.UTF_8));
        } catch (JsonException e) {
            json(ex, 400, Map.of("error", "the request is not JSON: " + e.getMessage()));
            return;
        }
        switch (path) {
            case "/api/jobs" -> start(ex, request, false);
            case "/api/plan" -> start(ex, request, true);
            case "/api/send" -> sendPlan(ex, request);
            case "/api/forget" -> {
                if (request.get("plan") instanceof String id) {
                    plans.remove(id);
                }
                json(ex, 200, Map.of("forgotten", true));
            }
            case "/api/answer" -> {
                Jobs.Answer a = jobs.answer(request.get("job"), request.get("question"),
                        Boolean.TRUE.equals(request.get("yes")), request.get("name"));
                json(ex, 200, switch (a) {
                    case TAKEN -> Map.of("taken", true);
                    case WRONG_NAME -> Map.of("error", WRONG_NAME);
                    case GONE -> Map.of("error", "the job does not wait for an answer any more. Nothing was sent.");
                });
            }
            case "/api/stop" -> json(ex, 200, Map.of("stopping", jobs.cancel(request.get("job"))));
            case "/api/settings" -> settings(ex, request);
            default -> json(ex, 404, Map.of("error", "not found"));
        }
    }

    /** Answers 500, when the answer has not started. */
    private void internalError(HttpExchange ex) {
        try {
            json(ex, 500, Map.of("error", "internal error"));
        } catch (IOException | RuntimeException e) {
            trace.accept("ui: the answer had started: " + Text.oneLine(String.valueOf(e)));
        }
    }

    private boolean authenticated(HttpExchange ex) {
        List<String> cookies = ex.getRequestHeaders().get("Cookie");
        if (cookies == null) {
            return false;
        }
        for (String header : cookies) {
            for (String c : header.split(";")) {
                String t = c.strip();
                if (t.startsWith(cookie + "=") && same(t.substring(cookie.length() + 1), token)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean same(String given, String expected) {
        return MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, Object> state() {
        synchronized (lock) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("site", settings.site());
            s.put("broadcast", settings.broadcast());
            s.put("originator", settings.originator());
            s.put("timeout", settings.timeout());
            s.put("anomalyReports", settings.anomalyReports());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("site", info.site());
            m.put("broadcast", info.broadcast());
            m.put("originator", info.originator());
            m.put("readOnly", info.readOnly());
            m.put("version", info.version());
            m.put("settings", s);
            m.put("configurations", configurations);
            return m;
        }
    }

    /** Changes the settings of the session. A plan that waits is forgotten: it was made with the earlier ones. */
    private void settings(HttpExchange ex, Map<String, Object> request) throws IOException {
        Settings next;
        try {
            Set<String> known = Set.of("site", "broadcast", "originator", "timeout", "anomalyReports");
            if (!known.containsAll(request.keySet())) {
                throw new IllegalArgumentException("a setting is unknown");
            }
            next = new Settings(setting(request, "site"), setting(request, "broadcast"),
                    setting(request, "originator"), setting(request, "timeout"),
                    Boolean.TRUE.equals(request.get("anomalyReports")));
        } catch (IllegalArgumentException e) {
            json(ex, 400, Map.of("error", String.valueOf(e.getMessage())));
            return;
        }
        String refused = null;
        synchronized (lock) {
            if (jobs.active()) {
                refused = "a job runs: stop it first";
            } else {
                try {
                    info = runner.check(next);
                    settings = next;
                    plans.clear();
                } catch (CliException e) {
                    refused = e.getMessage();
                }
            }
        }
        json(ex, 200, refused == null ? state() : Map.of("error", refused));
    }

    private static String setting(Map<String, Object> request, String name) {
        Object v = request.get(name);
        if (v == null || v.equals("")) {
            return null;
        }
        if (!(v instanceof String s) || s.length() > 256 || !s.chars().allMatch(c -> c >= 0x20 && c != 0x7f)) {
            throw new IllegalArgumentException("'" + name + "' is a text of at most 256 characters");
        }
        return s;
    }

    // ---- jobs

    private void start(HttpExchange ex, Map<String, Object> request, boolean change) throws IOException {
        Optional<Operations.Operation> found = Operations.find(request.get("operation"), change);
        if (found.isEmpty()) {
            json(ex, 400, Map.of("error", "unknown operation"));
            return;
        }
        Operations.Operation op = found.get();
        Operations.Call call;
        try {
            call = Operations.call(op, request.get("arguments"), new Operations.Names() {
                @Override
                public String file(String id) {
                    return files.find(id).orElseThrow(() -> new IllegalArgumentException(
                            "the file is gone: choose it again")).name();
                }

                @Override
                public String config(long index) {
                    if (index < 0 || index >= configurations.size()) {
                        throw new IllegalArgumentException("ui was not started with this configuration");
                    }
                    return configurations.get((int) index);
                }
            });
            guardProfile(op, call);
        } catch (IllegalArgumentException e) {
            json(ex, 400, Map.of("error", "invalid arguments: " + e.getMessage()));
            return;
        }
        boolean verbose = Boolean.TRUE.equals(request.get("verbose"));
        started(ex, op, call, change, verbose, change
                ? (globals, sink, stop) -> plan(globals, op, call, verbose, sink, stop)
                : (globals, sink, stop) -> {
                    Map<String, Object> m = run(globals, op, call, asking(op, call, sink), sink, stop);
                    if (op.name().startsWith("site-") && op.mode() == Operations.Mode.LOCAL) {
                        profilesChanged();
                    }
                    return m;
                });
    }

    /** A page never opens a read-only lock, also not the one of a profile. */
    private void guardProfile(Operations.Operation op, Operations.Call call) {
        boolean replaces = op.name().equals("site-add") && !call.options().contains("--read-only");
        if ((replaces || op.name().equals("site-remove")) && runner.locked(call.positionals().get(0))) {
            throw new IllegalArgumentException("the site profile is read-only, and this page never removes the lock. "
                    + "Use 'ethip " + String.join(" ", op.command()) + "' in a terminal");
        }
    }

    /** The profile of the session can be another one now. */
    private void profilesChanged() {
        synchronized (lock) {
            plans.clear();
            try {
                info = runner.check(settings);
            } catch (CliException e) {
                trace.accept("ui: " + Text.oneLine(e.getMessage()));
            }
        }
    }

    /** Asks the person inside a job that can change a device. */
    private static Confirmer asking(Operations.Operation op, Operations.Call call, Jobs.Sink sink) {
        return new Confirmer() {
            @Override
            public Optional<Boolean> ask(String question) {
                return Optional.of(false);
            }

            @Override
            public Optional<Boolean> ask(List<Change> plan, String question) {
                return Optional.of(op.mode() == Operations.Mode.ASK && sink.ask(plan.stream()
                        .map(c -> (Object) json(c)).toList(), Operations.typed(op, call, plan).orElse(null)));
            }
        };
    }

    /** The work of a job, with the global options that it keeps to its end. */
    private interface Command {
        Map<String, Object> run(List<String> globals, Jobs.Sink sink, StopSignal stop);
    }

    private void started(HttpExchange ex, Operations.Operation op, Operations.Call call, boolean plan,
            boolean verbose, Command command) throws IOException {
        Optional<String> id;
        // With the settings: they do not change while a job runs.
        synchronized (lock) {
            List<String> shown = op.settings() ? settings.globals() : List.of();
            List<String> globals = new ArrayList<>(shown);
            if (verbose) {
                globals.add("--verbose");
            }
            id = jobs.start(new Jobs.Spec(op.name(), Operations.shown(shown, op, call), op.change(), plan,
                    op.output().stream(), op.limit()), (sink, stop) -> command.run(globals, sink, stop));
        }
        if (id.isEmpty()) {
            json(ex, 429, Map.of("error", "too many jobs run: at most " + Jobs.MAX_ACTIVE + ", and "
                    + Jobs.MAX_LONG + " that run until they are stopped"));
        } else {
            json(ex, 200, Map.of("job", id.get()));
        }
    }

    /** Runs the command, and gives the fields of the last event. */
    private Map<String, Object> run(List<String> globals, Operations.Operation op, Operations.Call call,
            Confirmer confirmer, Jobs.Sink sink, StopSignal stop) {
        Path directory = null;
        if (op.directory()) {
            try {
                directory = files.open(sink.id(), call.files());
            } catch (IOException e) {
                return Map.of("code", 1, "error", "a file of the session cannot be used: " + SecureFiles.reason(e));
            }
        }
        String inside = directory == null ? null : directory + directory.getFileSystem().getSeparator();
        List<String> errors = new ArrayList<>();
        int code;
        String text;
        boolean large;
        boolean stream = op.output().stream();
        try (Capture document = new Capture(Jobs.MAX_JOB_CHARS);
                // A line that was cut is no JSON.
                Lines data = new Lines(line -> {
                    if (line.length() < Jobs.MAX_JOB_CHARS) {
                        sink.data(op.output() == Operations.Output.LOG ? Json.write(Text.oneLine(line), false) : line);
                    }
                }, Jobs.MAX_JOB_CHARS)) {
            // Closed before the errors are read: the last line can have no end.
            try (Lines notes = new Lines(line -> {
                String shown = inside == null ? line : known(line.replace(inside, ""), call);
                if (errors.size() < 100 && !line.startsWith("> ")) {
                    errors.add(shown);
                }
                sink.note(shown);
            }, MAX_ERROR)) {
                code = runner.run(new Run(globals, Operations.commandLine(op, call), confirmer, stop, sink::step,
                        directory), stream ? data : document, notes);
            }
            text = document.toString().strip();
            large = document.overflow() || data.cut();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("result", large || text.isEmpty() ? null
                : op.output() == Operations.Output.TEXT ? text : new Json.Raw(text));
        String error = large ? "the result is too large for the page" : code == 0 ? "" : String.join("\n", errors);
        m.put("error", error.isEmpty() ? null : error.length() > MAX_ERROR ? error.substring(0, MAX_ERROR) + "…"
                : error);
        if (directory != null) {
            if (NOT_RESTORED.matcher(text).find()) {
                files.keep(sink.id());
            }
            try {
                m.put("files", files.written(sink.id()).stream().map(SessionFiles.Entry::json).toList());
            } catch (IOException e) {
                trace.accept("ui: the files of a job cannot be listed: " + SecureFiles.reason(e));
            }
        }
        return m;
    }

    /** A line with the files under the names that the person knows. */
    private String known(String line, Operations.Call call) {
        String shown = line;
        for (int i = 0; i < call.files().size(); i++) {
            String name = files.find(call.files().get(i)).map(SessionFiles.Entry::name).orElse("");
            shown = shown.replace("in" + (i + 1) + "/" + name, name);
        }
        return shown;
    }

    /** The first step of a change: runs the command up to its question, and keeps the changes that it plans. */
    private Map<String, Object> plan(List<String> globals, Operations.Operation op, Operations.Call call,
            boolean verbose, Jobs.Sink sink, StopSignal stop) {
        AtomicReference<List<Change>> asked = new AtomicReference<>();
        Map<String, Object> m = run(globals, op, call, new Confirmer() {
            @Override
            public Optional<Boolean> ask(String question) {
                return Optional.of(false);
            }

            @Override
            public Optional<Boolean> ask(List<Change> plan, String question) {
                asked.set(plan);
                return Optional.of(false);
            }
        }, new Jobs.Sink() {
            @Override
            public String id() {
                return sink.id();
            }

            @Override
            public void step(String step, String outcome, int done, int total) {
                sink.step(step, outcome, done, total);
            }

            @Override
            public boolean ask(List<Object> changes, String name) {
                return false;
            }

            @Override
            public void data(String json) {
                sink.data(json);
            }

            @Override
            public void note(String line) {
                // The refusal at the end of a plan is no news for the person.
                if (asked.get() == null) {
                    sink.note(line);
                }
            }
        }, stop);
        if (asked.get() == null) {
            return m;
        }
        String id = HexFormat.of().formatHex(random(16));
        Optional<String> name = Operations.typed(op, call, asked.get());
        synchronized (plans) {
            Instant now = clock.instant();
            plans.values().removeIf(p -> p.expires().isBefore(now));
            if (plans.size() >= MAX_PLANS) {
                return Map.of("code", 5, "error", MAX_PLANS + " changes wait for a confirmation already");
            }
            plans.put(id, new Plan(op, call, asked.get(), name, verbose, now.plus(PLAN_TTL)));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", 0);
        result.put("plan", id);
        result.put("changes", asked.get().stream().map(UiServer::json).toList());
        result.put("name", name.orElse(null));
        return result;
    }

    private static Map<String, Object> json(Change c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("device", c.device());
        m.put("service", c.service());
        m.put("target", c.target());
        m.put("before", c.before());
        m.put("value", c.value());
        return m;
    }

    /**
     * The second step: runs the command again, and confirms the same changes only. In one step with the settings,
     * which forget every plan when they change.
     */
    private void sendPlan(HttpExchange ex, Map<String, Object> request) throws IOException {
        synchronized (lock) {
            Plan p = request.get("plan") instanceof String id ? plans.get(id) : null;
            if (p != null && p.name().isPresent() && !p.name().get().equals(request.get("name"))) {
                json(ex, 200, Map.of("error", WRONG_NAME));
                return;
            }
            plans.values().remove(p);
            if (p == null || p.expires().isBefore(clock.instant())) {
                json(ex, 410, Map.of("error", "the plan is unknown, used or expired (after " + PLAN_TTL.toMinutes()
                        + " min): plan the change again. Nothing was sent."));
                return;
            }
            started(ex, p.operation(), p.call(), false, p.verbose(), (globals, sink, stop) -> {
                AtomicBoolean changed = new AtomicBoolean();
                Map<String, Object> m = run(globals, p.operation(), p.call(), new Confirmer() {
                    @Override
                    public Optional<Boolean> ask(String question) {
                        return Optional.of(false);
                    }

                    @Override
                    public Optional<Boolean> ask(List<Change> plan, String question) {
                        boolean same = plan.equals(p.changes());
                        changed.set(!same);
                        return Optional.of(same && !stop.requested());
                    }
                }, sink, stop);
                if (changed.get()) {
                    m.put("error", "Not sent: the value before, or the device, changed since the plan. Nothing was sent. "
                            + "Plan the change again.");
                }
                trace.accept("ui: " + p.operation().name() + ": exit " + m.get("code"));
                return m;
            });
        }
    }

    private static byte[] random(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    private static void json(HttpExchange ex, int status, Object body) throws IOException {
        send(ex, status, "application/json; charset=utf-8", Json.write(body, false).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        }
    }
}
