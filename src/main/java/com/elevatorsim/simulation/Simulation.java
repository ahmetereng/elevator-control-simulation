package com.elevatorsim.simulation;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.core.Passenger;
import com.elevatorsim.core.SimulationClock;
import com.elevatorsim.elevator.Elevator;
import com.elevatorsim.mediator.ElevatorController;
import com.elevatorsim.mediator.FloorPanel;
import com.elevatorsim.observer.ElevatorObserver;
import com.elevatorsim.observer.FloorDisplay;
import com.elevatorsim.observer.StatisticsCollector;
import com.elevatorsim.strategy.DispatchStrategy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * Builds a building (cars, floor panels, floor displays) and drives it tick by tick.
 * This is the entry point used by the command line and by the tests.
 *
 * <p>Wiring of the patterns:
 * <ul>
 *   <li>every {@link Elevator} and {@link FloorPanel} is registered with one
 *       {@link ElevatorController} (Mediator);</li>
 *   <li>the controller receives the chosen {@link DispatchStrategy} (Strategy);</li>
 *   <li>one {@link FloorDisplay} per floor and a {@link StatisticsCollector} observe every car
 *       (Observer);</li>
 *   <li>each car starts in its idle state (State).</li>
 * </ul>
 */
public final class Simulation {

    private final BuildingConfig config;
    private final SimulationClock clock = new SimulationClock();
    private final ElevatorController controller;
    private final List<Elevator> elevators = new ArrayList<>();
    private final List<FloorPanel> floorPanels = new ArrayList<>();
    private final List<FloorDisplay> floorDisplays = new ArrayList<>();
    private final StatisticsCollector statistics = new StatisticsCollector();
    private final List<Passenger> passengers = new ArrayList<>();
    private final Deque<ScheduledRequest> scheduled = new ArrayDeque<>();

    private int nextPassengerId = 1;
    private int rejectedRequests;

    public Simulation(BuildingConfig config, DispatchStrategy strategy) {
        this.config = Objects.requireNonNull(config, "config");
        this.controller = new ElevatorController(clock, strategy);

        for (int i = 0; i < config.elevators(); i++) {
            String id = String.valueOf((char) ('A' + i));
            Elevator elevator = new Elevator(id, BuildingConfig.LOBBY, config.topFloor(),
                    config.capacity(), config.doorOpenTicks(), clock);
            controller.registerElevator(elevator);
            elevators.add(elevator);
        }
        for (int floor = BuildingConfig.LOBBY; floor <= config.topFloor(); floor++) {
            FloorPanel panel = new FloorPanel(floor, controller);
            controller.registerFloorPanel(panel);
            floorPanels.add(panel);

            FloorDisplay display = new FloorDisplay(floor);
            floorDisplays.add(display);
            addObserver(display);
        }
        addObserver(statistics);
    }

    /** Attaches an observer to every car. */
    public void addObserver(ElevatorObserver observer) {
        elevators.forEach(elevator -> elevator.addObserver(observer));
    }

    public void removeObserver(ElevatorObserver observer) {
        elevators.forEach(elevator -> elevator.removeObserver(observer));
    }

    /**
     * A passenger appears on {@code origin} and presses the hall button.
     *
     * @throws IllegalArgumentException for invalid floors
     * @throws IllegalStateException    while the fire alarm is active
     */
    public Passenger requestRide(int origin, int destination) {
        if (!config.isValidFloor(origin) || !config.isValidFloor(destination)) {
            throw new IllegalArgumentException("Floors must be between " + BuildingConfig.LOBBY
                    + " and " + config.topFloor());
        }
        if (origin == destination) {
            throw new IllegalArgumentException("Origin and destination must be different floors");
        }
        if (controller.isFireAlarmActive()) {
            throw new IllegalStateException("Fire alarm is active: elevators are out of service, please use the stairs");
        }
        Passenger passenger = new Passenger(nextPassengerId++, origin, destination, clock.now());
        passengers.add(passenger);
        floorPanels.get(origin).press(passenger);
        return passenger;
    }

    /**
     * Schedules future requests. Their ticks are relative to now: a request with tick 3 appears
     * three ticks from now.
     */
    public void schedule(List<ScheduledRequest> requests) {
        List<ScheduledRequest> merged = new ArrayList<>(scheduled);
        for (ScheduledRequest request : requests) {
            if (!config.isValidFloor(request.origin()) || !config.isValidFloor(request.destination())) {
                throw new IllegalArgumentException("Scheduled request uses a floor outside the building: " + request);
            }
            merged.add(new ScheduledRequest(clock.now() + request.tick(), request.origin(), request.destination()));
        }
        merged.sort(Comparator.comparingInt(ScheduledRequest::tick));   // stable: keeps input order per tick
        scheduled.clear();
        scheduled.addAll(merged);
    }

    /** Advances the whole building by one tick. */
    public void tick() {
        clock.advance();
        releaseDueRequests();
        controller.tick();
    }

    public void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            tick();
        }
    }

    /**
     * Runs until nothing is left to do or {@code maxTicks} ticks have passed.
     *
     * @return the number of ticks that were run
     */
    public int runUntilIdle(int maxTicks) {
        int ran = 0;
        while (!isIdle() && ran < maxTicks) {
            tick();
            ran++;
        }
        return ran;
    }

    /** No scheduled requests, nobody waiting, every car resting. */
    public boolean isIdle() {
        return scheduled.isEmpty() && controller.isQuiescent();
    }

    /** @return number of waiting passengers whose requests were cancelled */
    public int activateFireAlarm() {
        return controller.activateFireAlarm();
    }

    public void clearFireAlarm() {
        controller.clearFireAlarm();
    }

    private void releaseDueRequests() {
        while (!scheduled.isEmpty() && scheduled.peekFirst().tick() <= clock.now()) {
            ScheduledRequest request = scheduled.pollFirst();
            if (controller.isFireAlarmActive()) {
                rejectedRequests++;
            } else {
                requestRide(request.origin(), request.destination());
            }
        }
    }

    public long countPassengers(Passenger.Status status) {
        return passengers.stream().filter(passenger -> passenger.getStatus() == status).count();
    }

    public BuildingConfig getConfig() {
        return config;
    }

    public int getCurrentTick() {
        return clock.now();
    }

    public ElevatorController getController() {
        return controller;
    }

    public List<Elevator> getElevators() {
        return List.copyOf(elevators);
    }

    public Elevator getElevator(String id) {
        return elevators.stream()
                .filter(elevator -> elevator.getId().equalsIgnoreCase(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No elevator named " + id));
    }

    public List<FloorPanel> getFloorPanels() {
        return List.copyOf(floorPanels);
    }

    public List<FloorDisplay> getFloorDisplays() {
        return List.copyOf(floorDisplays);
    }

    public StatisticsCollector getStatistics() {
        return statistics;
    }

    public List<Passenger> getPassengers() {
        return List.copyOf(passengers);
    }

    public int getScheduledCount() {
        return scheduled.size();
    }

    public int getRejectedRequests() {
        return rejectedRequests;
    }
}
