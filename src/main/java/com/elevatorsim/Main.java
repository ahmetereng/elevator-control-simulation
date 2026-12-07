package com.elevatorsim;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.strategy.DirectionAwareStrategy;
import com.elevatorsim.web.SimulationSession;
import com.elevatorsim.web.WebServer;

import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Locale;

/**
 * Entry point. Starts the web interface on http://localhost:8080 and opens the browser.
 *
 * <pre>
 * java -jar target/elevator-sim.jar [--port N] [--no-browser] [--online]
 * </pre>
 *
 * The building (floors, cars, capacity) and the dispatch strategy are chosen in the page.
 * {@code --online} is used by the {@code Dockerfile}: the program listens on every network
 * interface, takes its port from the {@code PORT} variable that hosts such as Render set, and
 * opens no browser.
 */
public final class Main {

    private static final int DEFAULT_PORT = 8080;

    private Main() {
    }

    public static void main(String[] args) throws IOException {
        int port = DEFAULT_PORT;
        boolean openBrowser = true;
        boolean online = false;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> port = parsePort(args, ++i);
                case "--no-browser" -> openBrowser = false;
                case "--online" -> online = true;
                default -> {
                    System.err.println("Unknown option " + args[i]);
                    System.err.println("Usage: java -jar target/elevator-sim.jar [--port N] [--no-browser] [--online]");
                    System.exit(2);
                }
            }
        }

        InetSocketAddress address;
        if (online) {
            String hostedPort = System.getenv("PORT");
            if (hostedPort != null && !hostedPort.isBlank()) {
                port = Integer.parseInt(hostedPort.trim());
            }
            address = new InetSocketAddress(port);   // every network interface
        } else {
            address = new InetSocketAddress(InetAddress.getLoopbackAddress(), port);
        }

        WebServer server;
        try {
            server = new WebServer(Main::newSession, address);
        } catch (BindException e) {
            System.err.println("Port " + port + " is already in use. Try --port " + (port + 1));
            System.exit(1);
            return;
        }
        server.start();

        if (online) {
            System.out.println("Elevator Control Simulation is online on port " + server.port());
            return;
        }
        String url = "http://localhost:" + server.port();
        System.out.println("Elevator Control Simulation is running at " + url);
        System.out.println("Press Ctrl+C to stop.");
        if (openBrowser) {
            openInBrowser(url);
        }
        // The HTTP server thread keeps the program running until Ctrl+C.
    }

    /** Every visitor of the page gets a building of their own with the default settings. */
    private static SimulationSession newSession() {
        return new SimulationSession(BuildingConfig.defaults(), new DirectionAwareStrategy());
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
