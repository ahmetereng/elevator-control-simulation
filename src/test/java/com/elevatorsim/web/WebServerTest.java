package com.elevatorsim.web;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.core.Passenger;
import com.elevatorsim.strategy.DirectionAwareStrategy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Web: HTTP API and page")
class WebServerTest {

    private SimulationSession session;
    private WebServer server;
    private HttpClient client;
    private String base;

    @BeforeEach
    void start() throws IOException {
        session = new SimulationSession(BuildingConfig.defaults(), new DirectionAwareStrategy());
        server = new WebServer(() -> session, 0);   // any free port; every visitor gets this building
        server.start();
        base = "http://127.0.0.1:" + server.port();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String form) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void servesThePageAndItsAssets() throws Exception {
        HttpResponse<String> page = get("/");
        assertEquals(200, page.statusCode());
        assertTrue(page.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
        assertTrue(page.body().contains("<title>Elevator Control Simulation</title>"));

        assertEquals(200, get("/app.js").statusCode());
        assertEquals(200, get("/style.css").statusCode());
    }

    @Test
    void unknownOrUnsafePathsAreNotFound() throws Exception {
        assertEquals(404, get("/missing.js").statusCode());
        assertEquals(404, get("/%2e%2e/pom.xml").statusCode());
        assertEquals(404, get("/api/teleport").statusCode());
    }

    @Test
    void stateDescribesTheBuilding() throws Exception {
        HttpResponse<String> response = get("/api/state");

        assertEquals(200, response.statusCode());
        String body = response.body();
        assertTrue(body.contains("\"tick\":0"));
        assertTrue(body.contains("\"strategy\":\"direction-aware\""));
        assertTrue(body.contains("\"config\":{\"floors\":10,\"elevators\":3,\"capacity\":8"));
        assertTrue(body.contains("\"id\":\"C\""));
        assertTrue(body.contains("\"display\":[{\"car\":\"A\",\"text\":\"0-\"}"), "floor displays are part of the state");
    }

    @Test
    void aCallFollowedBySteppingDeliversThePassenger() throws Exception {
        HttpResponse<String> call = post("/api/request", "from=3&to=6");
        assertEquals(200, call.statusCode());
        assertTrue(call.body().contains("Car A is on its way"));
        assertTrue(call.body().contains("\"lit\":true,\"waiting\":1,\"assigned\":\"A\""), "the button shows the assigned car");

        HttpResponse<String> stepped = post("/api/step", "ticks=15");

        assertEquals(200, stepped.statusCode());
        assertTrue(stepped.body().contains("\"tick\":15"));
        assertEquals(1, session.simulation().countPassengers(Passenger.Status.DELIVERED));
        assertTrue(stepped.body().contains("got off"), "the event feed observer reached the page");
    }

    @Test
    void strategyCanBeSwappedOverHttp() throws Exception {
        HttpResponse<String> response = post("/api/strategy", "name=nearest");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("direction-aware -\\u003e nearest"), "'>' is escaped in JSON strings");
        assertTrue(response.body().contains("\"strategy\":\"nearest\""));
        assertEquals("nearest", session.simulation().getController().getStrategy().name());
    }

    @Test
    void badInputIsAnsweredWith400AndAMessage() throws Exception {
        assertError(post("/api/request", "from=4&to=4"), "different floors");
        assertError(post("/api/request", "from=x&to=4"), "not a valid number");
        assertError(post("/api/request", "from=4"), "Missing parameter 'to'");
        assertError(post("/api/step", "ticks=0"), "between 1 and");
        assertError(post("/api/strategy", "name=fastest"), "Unknown strategy");
        assertError(post("/api/reset", "floors=99"), "at most 40 floors");
    }

    @Test
    void fireAlarmBlocksCallsUntilCleared() throws Exception {
        HttpResponse<String> alarm = post("/api/fire", "active=true");
        assertTrue(alarm.body().contains("FIRE ALARM"));
        assertTrue(alarm.body().contains("\"fireAlarm\":true"));
        assertError(post("/api/request", "from=2&to=5"), "Fire alarm is active");

        post("/api/fire", "active=false");

        assertEquals(200, post("/api/request", "from=2&to=5").statusCode());
    }

    @Test
    void resetBuildsTheRequestedBuildingAndKeepsTheStrategy() throws Exception {
        post("/api/strategy", "name=least-busy");

        HttpResponse<String> response = post("/api/reset", "floors=5&elevators=2&capacity=4");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"config\":{\"floors\":5,\"elevators\":2,\"capacity\":4"));
        assertTrue(response.body().contains("\"strategy\":\"least-busy\""));
        assertEquals(2, session.simulation().getElevators().size());
    }

    @Test
    void randomTrafficIsScheduledAndServed() throws Exception {
        HttpResponse<String> response = post("/api/random", "count=12&pattern=evening&seed=4");
        assertTrue(response.body().contains("\"scheduled\":12"));

        post("/api/step", "ticks=300");

        assertEquals(12, session.simulation().countPassengers(Passenger.Status.DELIVERED));
    }

    @Test
    void compareRunsEveryStrategyWithoutTouchingTheLiveBuilding() throws Exception {
        HttpResponse<String> response = get("/api/compare?pattern=mixed&count=20&seed=3&runs=2");

        assertEquals(200, response.statusCode());
        String body = response.body();
        assertTrue(body.contains("\"strategy\":\"nearest\""));
        assertTrue(body.contains("\"strategy\":\"least-busy\""));
        assertTrue(body.contains("\"strategy\":\"direction-aware\""));
        assertTrue(body.contains("\"bestWait\":"));
        assertTrue(body.contains("seeds 3-4"));
        assertEquals(0, session.simulation().getCurrentTick());
    }

    @Test
    void everyBrowserGetsItsOwnBuilding() throws Exception {
        WebServer online = new WebServer(
                () -> new SimulationSession(BuildingConfig.defaults(), new DirectionAwareStrategy()), 0);
        online.start();
        try {
            String url = "http://127.0.0.1:" + online.port();
            HttpClient first = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
            HttpClient second = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

            first.send(HttpRequest.newBuilder(URI.create(url + "/api/step"))
                            .header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(HttpRequest.BodyPublishers.ofString("ticks=5")).build(),
                    HttpResponse.BodyHandlers.ofString());

            assertTrue(stateOf(first, url).contains("\"tick\":5"), "the cookie brings the first browser back to its building");
            assertTrue(stateOf(second, url).contains("\"tick\":0"), "the second browser has a building of its own");
        } finally {
            online.stop();
        }
    }

    @Test
    void headRequestsFromUptimeMonitorsAreAnswered() throws Exception {
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create(base + "/"))
                .method("HEAD", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertEquals("", response.body());
    }

    private static String stateOf(HttpClient browser, String url) throws IOException, InterruptedException {
        return browser.send(HttpRequest.newBuilder(URI.create(url + "/api/state")).GET().build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }

    private static void assertError(HttpResponse<String> response, String expectedText) {
        assertEquals(400, response.statusCode(), response.body());
        assertTrue(response.body().contains("\"error\":"), response.body());
        assertTrue(response.body().contains(expectedText), response.body());
    }
}
