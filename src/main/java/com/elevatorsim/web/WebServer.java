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
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import static com.elevatorsim.web.Json.object;

/**
 * Serves the single-page web interface and a small JSON API on top of a {@link SimulationSession}.
 * Uses the HTTP server that ships with the JDK, so no extra dependencies are needed.
 * It listens on the loopback address only, so the simulation is not exposed to the network.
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

    private final HttpServer server;
    private final SimulationSession session;

    public WebServer(SimulationSession session, int port) throws IOException {
        this.session = Objects.requireNonNull(session, "session");
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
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
                Object response = route(route, params);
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

    private Object route(String route, Map<String, String> params) {
        return switch (route) {
            case "GET /api/state" -> session.state();
            case "POST /api/request" -> withState(session.requestRide(intParam(params, "from"), intParam(params, "to")));
            case "POST /api/step" -> {
                session.step(params.containsKey("ticks") ? intParam(params, "ticks") : 1);
                yield withState(null);
            }
            case "POST /api/strategy" -> withState(session.setStrategy(required(params, "name")));
            case "POST /api/fire" -> withState(session.setFireAlarm(Boolean.parseBoolean(required(params, "active"))));
            case "POST /api/random" -> withState(session.scheduleRandom(
                    pattern(params), intParam(params, "count"),
                    params.getOrDefault("seed", "").isBlank() ? null : (long) intParam(params, "seed")));
            case "POST /api/reset" -> {
                BuildingConfig current = session.config();
                BuildingConfig next = new BuildingConfig(
                        params.containsKey("floors") ? intParam(params, "floors") : current.floors(),
                        params.containsKey("elevators") ? intParam(params, "elevators") : current.elevators(),
                        params.containsKey("capacity") ? intParam(params, "capacity") : current.capacity(),
                        current.doorOpenTicks());
                yield withState(session.reset(next));
            }
            case "GET /api/compare" -> session.compare(pattern(params),
                    params.containsKey("count") ? intParam(params, "count") : 40,
                    params.containsKey("seed") ? intParam(params, "seed") : 1,
                    params.containsKey("runs") ? intParam(params, "runs") : 1);
            default -> throw new NotFound();
        };
    }

    private Map<String, Object> withState(String message) {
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
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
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
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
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
