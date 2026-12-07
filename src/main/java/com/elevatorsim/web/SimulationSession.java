package com.elevatorsim.web;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.core.Direction;
import com.elevatorsim.core.HallCall;
import com.elevatorsim.core.Passenger;
import com.elevatorsim.elevator.Elevator;
import com.elevatorsim.mediator.ElevatorController;
import com.elevatorsim.mediator.FloorPanel;
import com.elevatorsim.observer.ElevatorEvent;
import com.elevatorsim.observer.FloorDisplay;
import com.elevatorsim.observer.StatisticsReport;
import com.elevatorsim.simulation.ScenarioGenerator;
import com.elevatorsim.simulation.ScheduledRequest;
import com.elevatorsim.simulation.Simulation;
import com.elevatorsim.simulation.StrategyComparison;
import com.elevatorsim.simulation.TrafficPattern;
import com.elevatorsim.strategy.DispatchStrategies;
import com.elevatorsim.strategy.DispatchStrategy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import static com.elevatorsim.web.Json.object;

/**
 * The simulation behind the web page. Turns browser actions into calls on {@link Simulation}
 * and turns the simulation into plain maps/lists that {@link Json} can serialise.
 * All methods are synchronized, so the page can never see a half-finished tick.
 */
public final class SimulationSession {

    public static final int MAX_FLOORS = 40;
    public static final int MAX_ELEVATORS = 8;
    public static final int MAX_CAPACITY = 30;
    private static final int MAX_STEP = 500;
    private static final int MAX_RANDOM = 500;
    private static final int MAX_COMPARE_PASSENGERS = 500;
    private static final int MAX_COMPARE_RUNS = 200;
    private static final int COMPARE_TICK_LIMIT = 50_000;
    private static final int EVENT_HISTORY = 400;
    private static final int EVENTS_PER_STATE = 150;

    private BuildingConfig config;
    private Simulation simulation;
    private WebEventFeed eventFeed;

    public SimulationSession(BuildingConfig config, DispatchStrategy strategy) {
        rebuild(validate(config), strategy);
    }

    // ------------------------------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------------------------------

    public synchronized String requestRide(int from, int to) {
        Passenger passenger = simulation.requestRide(from, to);
        HallCall call = new HallCall(from, passenger.direction());
        ElevatorController controller = simulation.getController();
        Optional<Elevator> car = controller.assignedElevator(call);
        return car.map(elevator -> String.format(Locale.ROOT, "%s: floor %d to %d. Car %s is on its way (%s).",
                        passenger, from, to, elevator.getId(), controller.getStrategy().name()))
                .orElse(String.format(Locale.ROOT, "%s: floor %d to %d. No free car right now, the call is queued.",
                        passenger, from, to));
    }

    public synchronized void step(int ticks) {
        if (ticks < 1 || ticks > MAX_STEP) {
            throw new IllegalArgumentException("ticks must be between 1 and " + MAX_STEP);
        }
        simulation.run(ticks);
    }

    public synchronized String setStrategy(String name) {
        DispatchStrategy strategy = DispatchStrategies.byName(name).orElseThrow(() ->
                new IllegalArgumentException("Unknown strategy '" + name + "'"));
        String previous = simulation.getController().getStrategy().name();
        simulation.getController().setStrategy(strategy);
        return "Dispatch strategy changed at runtime: " + previous + " -> " + strategy.name();
    }

    public synchronized String setFireAlarm(boolean active) {
        ElevatorController controller = simulation.getController();
        if (active == controller.isFireAlarmActive()) {
            return active ? "The fire alarm is already active." : "The fire alarm is not active.";
        }
        if (active) {
            int cancelled = simulation.activateFireAlarm();
            return "FIRE ALARM: every car returns to the lobby. " + cancelled
                    + " waiting passenger(s) sent to the stairs.";
        }
        simulation.clearFireAlarm();
        return "Fire alarm cleared: normal service resumes.";
    }

    public synchronized String scheduleRandom(TrafficPattern pattern, int count, Long seed) {
        if (count < 1 || count > MAX_RANDOM) {
            throw new IllegalArgumentException("Passenger count must be between 1 and " + MAX_RANDOM);
        }
        long actualSeed = seed != null ? seed : ThreadLocalRandom.current().nextInt(100_000);
        simulation.schedule(ScenarioGenerator.generate(pattern, count, config.floors(), actualSeed));
        return String.format(Locale.ROOT, "Scheduled %d passengers (%s, seed %d) over the next %d ticks.",
                count, pattern.description(), actualSeed, count);
    }

    public synchronized String reset(BuildingConfig newConfig) {
        DispatchStrategy current = simulation.getController().getStrategy();
        rebuild(validate(newConfig), DispatchStrategies.byName(current.name()).orElse(current));
        return String.format(Locale.ROOT, "New building: %d floors, %d cars, capacity %d.",
                config.floors(), config.elevators(), config.capacity());
    }

    /** Runs every strategy on the same generated scenarios; does not touch the live simulation. */
    public Map<String, Object> compare(TrafficPattern pattern, int count, int seed, int runs) {
        if (count < 1 || count > MAX_COMPARE_PASSENGERS) {
            throw new IllegalArgumentException("Passenger count must be between 1 and " + MAX_COMPARE_PASSENGERS);
        }
        if (runs < 1 || runs > MAX_COMPARE_RUNS) {
            throw new IllegalArgumentException("Runs must be between 1 and " + MAX_COMPARE_RUNS);
        }
        BuildingConfig building;
        synchronized (this) {
            building = config;
        }
        List<List<ScheduledRequest>> scenarios = new ArrayList<>();
        for (int run = 0; run < runs; run++) {
            scenarios.add(ScenarioGenerator.generate(pattern, count, building.floors(), seed + run));
        }
        List<StrategyComparison.Result> results =
                StrategyComparison.run(building, scenarios, DispatchStrategies.all(), COMPARE_TICK_LIMIT);

        List<Map<String, Object>> rows = new ArrayList<>();
        for (StrategyComparison.Result result : results) {
            rows.add(object(
                    "strategy", result.strategy(),
                    "runs", result.runs(),
                    "delivered", result.delivered(),
                    "averageWait", round(result.averageWait()),
                    "maxWait", round(result.maxWait()),
                    "averageRide", round(result.averageRide()),
                    "averageJourney", round(result.averageJourney()),
                    "floorsTravelled", round(result.floorsTravelled()),
                    "ticks", round(result.ticks()),
                    "finished", result.finished()));
        }
        String seeds = runs == 1 ? "seed " + seed : "seeds " + seed + "-" + (seed + runs - 1);
        return object(
                "scenario", String.format(Locale.ROOT, "%s, %d passengers, %s, %d floors, %d cars",
                        pattern.description(), count, seeds, building.floors(), building.elevators()),
                "results", rows,
                "bestWait", best(results, Comparator.comparingDouble(StrategyComparison.Result::averageWait)),
                "bestJourney", best(results, Comparator.comparingDouble(StrategyComparison.Result::averageJourney)),
                "leastTravel", best(results, Comparator.comparingDouble(StrategyComparison.Result::floorsTravelled)));
    }

    // ------------------------------------------------------------------------------------------
    // State for the page
    // ------------------------------------------------------------------------------------------

    public synchronized Map<String, Object> state() {
        ElevatorController controller = simulation.getController();
        List<Elevator> cars = simulation.getElevators();

        List<Map<String, Object>> strategies = new ArrayList<>();
        for (DispatchStrategy strategy : DispatchStrategies.all()) {
            strategies.add(object("name", strategy.name(), "description", strategy.description()));
        }

        List<Map<String, Object>> carStates = new ArrayList<>();
        for (Elevator car : cars) {
            List<Map<String, Object>> hallCalls = new ArrayList<>();
            car.getAssignedHallCalls().forEach(call ->
                    hallCalls.add(object("floor", call.floor(), "direction", call.direction())));
            carStates.add(object(
                    "id", car.getId(),
                    "floor", car.getCurrentFloor(),
                    "direction", car.getDirection(),
                    "state", car.getStateName(),
                    "load", car.getPassengerCount(),
                    "capacity", car.getCapacity(),
                    "cabinStops", new ArrayList<>(car.getCabinStops()),
                    "hallCalls", hallCalls,
                    "floorsTravelled", car.getFloorsTravelled(),
                    "inService", car.isAvailableForDispatch()));
        }

        List<FloorDisplay> displays = simulation.getFloorDisplays();
        List<Map<String, Object>> floors = new ArrayList<>();
        for (FloorPanel panel : simulation.getFloorPanels()) {
            FloorDisplay display = displays.get(panel.getFloor());
            List<Map<String, Object>> indicators = new ArrayList<>();
            for (Elevator car : cars) {
                indicators.add(object("car", car.getId(), "text", display.indicatorFor(car.getId())));
            }
            floors.add(object(
                    "floor", panel.getFloor(),
                    "up", hallButton(controller, panel, Direction.UP),
                    "down", hallButton(controller, panel, Direction.DOWN),
                    "display", indicators));
        }

        StatisticsReport report = simulation.getStatistics().report();
        Map<String, Object> stats = object(
                "boarded", report.boarded(),
                "delivered", report.delivered(),
                "evacuated", report.evacuated(),
                "averageWait", round(report.averageWait()),
                "maxWait", report.maxWait(),
                "averageRide", round(report.averageRide()),
                "averageJourney", round(report.averageJourney()),
                "floorsTravelled", report.floorsTravelled());

        Map<String, Object> counts = object(
                "waiting", simulation.countPassengers(Passenger.Status.WAITING),
                "riding", simulation.countPassengers(Passenger.Status.RIDING),
                "delivered", simulation.countPassengers(Passenger.Status.DELIVERED),
                "evacuated", simulation.countPassengers(Passenger.Status.EVACUATED),
                "cancelled", simulation.countPassengers(Passenger.Status.CANCELLED),
                "scheduled", simulation.getScheduledCount(),
                "rejected", simulation.getRejectedRequests());

        List<Map<String, Object>> events = new ArrayList<>();
        for (WebEventFeed.Entry entry : eventFeed.latest(EVENTS_PER_STATE)) {
            ElevatorEvent event = entry.event();
            events.add(object(
                    "seq", entry.sequence(),
                    "tick", event.tick(),
                    "type", event.type(),
                    "car", event.elevatorId(),
                    "floor", event.floor(),
                    "state", event.stateName(),
                    "detail", event.detail()));
        }

        return object(
                "tick", simulation.getCurrentTick(),
                "strategy", controller.getStrategy().name(),
                "strategies", strategies,
                "fireAlarm", controller.isFireAlarmActive(),
                "idle", simulation.isIdle(),
                "config", object(
                        "floors", config.floors(),
                        "elevators", config.elevators(),
                        "capacity", config.capacity(),
                        "doorOpenTicks", config.doorOpenTicks()),
                "limits", object("floors", MAX_FLOORS, "elevators", MAX_ELEVATORS, "capacity", MAX_CAPACITY),
                "counts", counts,
                "cars", carStates,
                "floors", floors,
                "stats", stats,
                "events", events);
    }

    public synchronized BuildingConfig config() {
        return config;
    }

    /** For tests. */
    synchronized Simulation simulation() {
        return simulation;
    }

    // ------------------------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------------------------

    private void rebuild(BuildingConfig newConfig, DispatchStrategy strategy) {
        config = newConfig;
        simulation = new Simulation(newConfig, Objects.requireNonNull(strategy, "strategy"));
        eventFeed = new WebEventFeed(EVENT_HISTORY);
        simulation.addObserver(eventFeed);
    }

    private static BuildingConfig validate(BuildingConfig candidate) {
        if (candidate.floors() > MAX_FLOORS) {
            throw new IllegalArgumentException("The web view supports at most " + MAX_FLOORS + " floors");
        }
        if (candidate.elevators() > MAX_ELEVATORS) {
            throw new IllegalArgumentException("The web view supports at most " + MAX_ELEVATORS + " cars");
        }
        if (candidate.capacity() > MAX_CAPACITY) {
            throw new IllegalArgumentException("Capacity can be at most " + MAX_CAPACITY);
        }
        return candidate;
    }

    private static Map<String, Object> hallButton(ElevatorController controller, FloorPanel panel, Direction direction) {
        Optional<Elevator> assigned = controller.assignedElevator(new HallCall(panel.getFloor(), direction));
        return object(
                "lit", panel.isLit(direction),
                "waiting", panel.waitingCount(direction),
                "assigned", assigned.map(Elevator::getId).orElse(null));
    }

    private static String best(List<StrategyComparison.Result> results, Comparator<StrategyComparison.Result> order) {
        return results.stream().min(order).map(StrategyComparison.Result::strategy).orElse(null);
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
