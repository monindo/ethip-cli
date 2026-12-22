package com.monindo.protocol.ethip.cli.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * The {@code /metrics} endpoint of {@code serve}: the counters as Prometheus text, on the HTTP server of the JDK. It
 * answers GET and HEAD of {@code /metrics} only, has no authentication and changes nothing. One thread answers the
 * requests, one at a time. The caller chooses the address; there is no default.
 */
public final class MetricsEndpoint implements AutoCloseable {

    /** The media type of the Prometheus text format. */
    public static final String CONTENT_TYPE = "text/plain; version=0.0.4; charset=utf-8";

    private static final int BACKLOG = 8;
    /** The bytes of a request body read and dropped at most; a longer body ends the connection. */
    private static final int DRAINED_BODY = 4096;

    private final HttpServer server;
    private final ExecutorService executor;

    private MetricsEndpoint(HttpServer server, ExecutorService executor) {
        this.server = server;
        this.executor = executor;
    }

    /**
     * Opens the endpoint.
     *
     * @param address the address and port to listen on
     * @param body makes the text of each answer
     * @return the endpoint, listening
     * @throws IOException if the address cannot be bound
     */
    public static MetricsEndpoint start(InetSocketAddress address, Supplier<String> body) throws IOException {
        Objects.requireNonNull(body, "body");
        HttpServer server = HttpServer.create(Objects.requireNonNull(address, "address"), BACKLOG);
        ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ethip-serve-metrics");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(executor);
        server.createContext("/", exchange -> answer(exchange, body));
        server.start();
        return new MetricsEndpoint(server, executor);
    }

    private static void answer(HttpExchange exchange, Supplier<String> body) throws IOException {
        try (exchange; InputStream in = exchange.getRequestBody()) {
            in.readNBytes(DRAINED_BODY);
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            String method = exchange.getRequestMethod();
            if (!"/metrics".equals(exchange.getRequestURI().getPath())) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            if (!"GET".equals(method) && !"HEAD".equals(method)) {
                exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            byte[] text = body.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", CONTENT_TYPE);
            if ("HEAD".equals(method)) {
                exchange.sendResponseHeaders(200, -1);
                return;
            }
            exchange.sendResponseHeaders(200, text.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(text);
            }
        }
    }

    /** The address that the endpoint listens on: with the port chosen by the system when 0 was given. */
    public InetSocketAddress address() {
        return server.getAddress();
    }

    /** Stops the endpoint at once. Idempotent. */
    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}
