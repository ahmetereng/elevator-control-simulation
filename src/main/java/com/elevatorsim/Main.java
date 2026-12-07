package com.elevatorsim;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.strategy.DirectionAwareStrategy;
import com.elevatorsim.web.SimulationSession;
import com.elevatorsim.web.WebServer;

import java.io.IOException;
import java.net.BindException;
import java.util.List;
import java.util.Locale;

/**
 * Entry point. Starts the web interface on http://localhost:8080 and opens the browser.
 *
 * <pre>
 * java -jar target/elevator-sim.jar [--port N] [--no-browser]
 * </pre>
 *
 * The building (floors, cars, capacity) and the dispatch strategy are chosen in the page.
 */
public final class Main {

    private static final int DEFAULT_PORT = 8080;

    private Main() {
    }

    public static void main(String[] args) throws IOException {
        int port = DEFAULT_PORT;
        boolean openBrowser = true;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> port = parsePort(args, ++i);
                case "--no-browser" -> openBrowser = false;
                default -> {
                    System.err.println("Unknown option " + args[i]);
                    System.err.println("Usage: java -jar target/elevator-sim.jar [--port N] [--no-browser]");
                    System.exit(2);
                }
            }
        }

        SimulationSession session = new SimulationSession(BuildingConfig.defaults(), new DirectionAwareStrategy());
        WebServer server;
        try {
            server = new WebServer(session, port);
        } catch (BindException e) {
            System.err.println("Port " + port + " is already in use. Try --port " + (port + 1));
            System.exit(1);
            return;
        }
        server.start();

        String url = "http://localhost:" + server.port();
        System.out.println("Elevator Control Simulation is running at " + url);
        System.out.println("Press Ctrl+C to stop.");
        if (openBrowser) {
            openInBrowser(url);
        }
        // The HTTP server thread keeps the program running until Ctrl+C.
    }

    private static int parsePort(String[] args, int index) {
        try {
            return Integer.parseInt(args[index]);
        } catch (ArrayIndexOutOfBoundsException | NumberFormatException e) {
            System.err.println("--port needs a number, e.g. --port 8081");
            System.exit(2);
            return DEFAULT_PORT;
        }
    }

    /** Best effort: the page is still reachable by typing the URL if this fails. */
    private static void openInBrowser(String url) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<String> command;
        if (os.contains("mac")) {
            command = List.of("open", url);
        } else if (os.contains("win")) {
            command = List.of("rundll32", "url.dll,FileProtocolHandler", url);
        } else {
            command = List.of("xdg-open", url);
        }
        try {
            new ProcessBuilder(command).redirectErrorStream(true).start();
        } catch (IOException e) {
            System.out.println("Open " + url + " in your browser.");
        }
    }
}
