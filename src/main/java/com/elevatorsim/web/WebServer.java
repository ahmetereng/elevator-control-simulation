package com.elevatorsim.web;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.simulation.TrafficPattern;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import static com.elevatorsim.web.Json.object;

/**
 * Serves the single-page web interface and a small JSON API on top of a {@link SimulationSession}.
 * Uses the HTTP server that ships with the JDK, so no extra dependencies are needed.
 * <p>
 * Every browser gets its own building: the first API call creates a session and sets a cookie
 * that points to it, so people using the online version do not disturb each other.
 *
 * <pre>
 * GET  /api/state                               current state
 * POST /api/request   from, to                  a passenger calls a car
 * POST /api/step      ticks                     advance time
 * POST /api/strategy  name                      swap the dispatching algorithm
 * POST /api/fire      active=true|false         fire alarm on / off
 * POST /api/random    count, pattern, [seed]    schedule random passengers
 * POST /api/reset     [floors, elevators, capacity]   new building
 * GET  /api/compare   pattern, count, seed, runs     compare all strategies
 * </pre>
 * Every POST answers {@code {"message": ..., "state": ...}}; errors answer {@code {"error": ...}}
 * with status 400.
 */
public final class WebServer {

    private static final Pattern STATIC_NAME = Pattern.compile("[A-Za-z0-9_-]+\\.(html|css|js|svg|ico)");
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "html", "text/html; charset=utf-8",
            "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8",
            "svg", "image/svg+xml",
            "ico", "image/x-icon");

    private static final String COOKIE = "sim";
    /** Buildings kept in memory; when more visitors come, the one unused for longest is dropped. */
    private static final int MAX_VISITORS = 50;

    private final HttpServer server;
    private final Supplier<SimulationSession> newSession;
    private final Map<String, SimulationSession> visitors = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, SimulationSession> eldest) {
            return size() > MAX_VISITORS;
        }
    };

    /** Listens on the loopback address only, so the simulation is not exposed to the network. */
    public WebServer(Supplier<SimulationSession> newSession, int port) throws IOException {
        this(newSession, new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
    }

    /** Listens on the given address; {@code Main} uses this when the program runs online. */
    public WebServer(Supplier<SimulationSession> newSession, InetSocketAddress address) throws IOException {
        this.newSession = Objects.requireNonNull(newSession, "newSession");
        this.server = HttpServer.create(address, 0);
        server.createContext("/api/", this::handleApi);
        server.createContext("/", this::handleStatic);
        server.setExecutor(null);   // one request at a time: simple and safe for a simulation
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
    }

    /** The port actually used (useful when started with port 0). */
    public int port() {
        return server.getAddress().getPort();
    }

    // ------------------------------------------------------------------------------------------
    // API
    // ------------------------------------------------------------------------------------------

    private void handleApi(HttpExchange exchange) throws IOException {
        try {
            String route = exchange.getRequestMethod().toUpperCase(Locale.ROOT) + " " + exchange.getRequestURI().getPath();
            Map<String, String> params = new HashMap<>(Json.parseForm(exchange.getRequestURI().getRawQuery()));
            params.putAll(Json.parseForm(readBody(exchange)));
            try {
                Object response = route(sessionFor(exchange), route, params);
                send(exchange, 200, "application/json; charset=utf-8", Json.write(response));
            } catch (NotFound e) {
                send(exchange, 404, "application/json; charset=utf-8", Json.write(object("error", "Unknown endpoint " + route)));
            } catch (IllegalArgumentException | IllegalStateException e) {
                send(exchange, 400, "application/json; charset=utf-8", Json.write(object("error", e.getMessage())));
            } catch (RuntimeException e) {
                send(exchange, 500, "application/json; charset=utf-8",
                        Json.write(object("error", "Internal error: " + e.getClass().getSimpleName())));
            }
        } finally {
            exchange.close();
        }
    }

    /** The visitor's building, found by cookie; a new visitor gets a new building and a cookie. */
    private SimulationSession sessionFor(HttpExchange exchange) {
        String id = cookie(exchange);
        SimulationSession session = id == null ? null : visitors.get(id);
        if (session == null) {
            id = UUID.randomUUID().toString();
            session = newSession.get();
            visitors.put(id, session);
            exchange.getResponseHeaders().add("Set-Cookie", COOKIE + "=" + id + "; Path=/; HttpOnly; SameSite=Lax");
        }
        return session;
    }

    private static String cookie(HttpExchange exchange) {
        for (String header : exchange.getRequestHeaders().getOrDefault("Cookie", List.of())) {
            for (String part : header.split(";")) {
                String[] pair = part.trim().split("=", 2);
                if (pair.length == 2 && pair[0].equals(COOKIE)) {
                    return pair[1];
                }
            }
        }
        return null;
    }

    private static Object route(SimulationSession session, String route, Map<String, String> params) {
        return switch (route) {
            case "GET /api/state" -> session.state();
            case "POST /api/request" -> withState(session, session.requestRide(intParam(params, "from"), intParam(params, "to")));
            case "POST /api/step" -> {
                session.step(params.containsKey("ticks") ? intParam(params, "ticks") : 1);
                yield withState(session, null);
            }
            case "POST /api/strategy" -> withState(session, session.setStrategy(required(params, "name")));
            case "POST /api/fire" -> withState(session, session.setFireAlarm(Boolean.parseBoolean(required(params, "active"))));
            case "POST /api/random" -> withState(session, session.scheduleRandom(
                    pattern(params), intParam(params, "count"),
                    params.getOrDefault("seed", "").isBlank() ? null : (long) intParam(params, "seed")));
            case "POST /api/reset" -> {
                BuildingConfig current = session.config();
                BuildingConfig next = new BuildingConfig(
                        params.containsKey("floors") ? intParam(params, "floors") : current.floors(),
                        params.containsKey("elevators") ? intParam(params, "elevators") : current.elevators(),
                        params.containsKey("capacity") ? intParam(params, "capacity") : current.capacity(),
                        current.doorOpenTicks());
                yield withState(session, session.reset(next));
            }
            case "GET /api/compare" -> session.compare(pattern(params),
                    params.containsKey("count") ? intParam(params, "count") : 40,
                    params.containsKey("seed") ? intParam(params, "seed") : 1,
                    params.containsKey("runs") ? intParam(params, "runs") : 1);
            default -> throw new NotFound();
        };
    }

    private static Map<String, Object> withState(SimulationSession session, String message) {
        return object("message", message, "state", session.state());
    }

    private static TrafficPattern pattern(Map<String, String> params) {
        String key = params.getOrDefault("pattern", "mixed");
        return TrafficPattern.byKey(key).orElseThrow(() ->
                new IllegalArgumentException("Unknown traffic pattern '" + key + "'"));
    }

    private static String required(Map<String, String> params, String name) {
        String value = params.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing parameter '" + name + "'");
        }
        return value;
    }

    private static int intParam(Map<String, String> params, String name) {
        String value = required(params, name);
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + value + "' is not a valid number for " + name);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Static files (the page itself), loaded from the classpath folder /web
    // ------------------------------------------------------------------------------------------

    private void handleStatic(HttpExchange exchange) throws IOException {
        try {
            String method = exchange.getRequestMethod();
            // HEAD is what uptime monitors usually send to check that the site is up.
            if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
                send(exchange, 405, "text/plain; charset=utf-8", "Method not allowed");
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String name = "/".equals(path) ? "index.html" : path.substring(1);
            if (!STATIC_NAME.matcher(name).matches()) {
                send(exchange, 404, "text/plain; charset=utf-8", "Not found");
                return;
            }
            try (InputStream resource = WebServer.class.getResourceAsStream("/web/" + name)) {
                if (resource == null) {
                    send(exchange, 404, "text/plain; charset=utf-8", "Not found");
                    return;
                }
                String extension = name.substring(name.lastIndexOf('.') + 1);
                send(exchange, 200, CONTENT_TYPES.get(extension), resource.readAllBytes());
            }
        } finally {
            exchange.close();
        }
    }

    // ------------------------------------------------------------------------------------------
    // HTTP helpers
    // ------------------------------------------------------------------------------------------

    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream body = exchange.getRequestBody()) {
            return new String(body.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void send(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        send(exchange, status, contentType, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        if (body.length == 0 || "HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(status, -1);   // headers only
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static final class NotFound extends RuntimeException {
        NotFound() {
            super(null, null, false, false);
        }
    }
}
