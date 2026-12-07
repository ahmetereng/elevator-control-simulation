package com.elevatorsim.simulation;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.core.Passenger;
import com.elevatorsim.observer.EventType;
import com.elevatorsim.observer.StatisticsReport;
import com.elevatorsim.strategy.DispatchStrategies;
import com.elevatorsim.strategy.DispatchStrategy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Simulation: end-to-end behaviour")
class SimulationTest {

    private static final BuildingConfig BUILDING = new BuildingConfig(12, 3, 6, 2);
    private static final int PASSENGERS = 60;

    static Stream<Arguments> everyStrategyPatternAndSeed() {
        List<Arguments> cases = new ArrayList<>();
        for (String strategy : DispatchStrategies.names()) {
            for (TrafficPattern pattern : TrafficPattern.values()) {
                LongStream.rangeClosed(1, 8).forEach(seed -> cases.add(Arguments.of(strategy, pattern, seed)));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} / {1} / seed {2}")
    @MethodSource("everyStrategyPatternAndSeed")
    void everyPassengerEventuallyArrives(String strategyName, TrafficPattern pattern, long seed) {
        DispatchStrategy strategy = DispatchStrategies.byName(strategyName).orElseThrow();
        Simulation simulation = new Simulation(BUILDING, strategy);
        simulation.schedule(ScenarioGenerator.generate(pattern, PASSENGERS, BUILDING.floors(), seed));

        simulation.runUntilIdle(10_000);

        assertTrue(simulation.isIdle(), "the building never settled");
        assertEquals(PASSENGERS, simulation.countPassengers(Passenger.Status.DELIVERED));
    }

    @Test
    void carsNeverCarryMoreThanTheirCapacity() {
        BuildingConfig smallCars = new BuildingConfig(10, 2, 3, 2);
        Simulation simulation = new Simulation(smallCars, DispatchStrategies.byName("nearest").orElseThrow());
        List<Integer> overloads = new ArrayList<>();
        simulation.addObserver(event -> {
            if (event.load() > smallCars.capacity()) {
                overloads.add(event.load());
            }
        });
        simulation.schedule(ScenarioGenerator.generate(TrafficPattern.MORNING, 80, smallCars.floors(), 11));

        simulation.runUntilIdle(10_000);

        assertTrue(overloads.isEmpty(), "overloaded: " + overloads);
        assertEquals(80, simulation.countPassengers(Passenger.Status.DELIVERED));
    }

    @Test
    void sameScenarioAndStrategyGiveIdenticalResults() {
        List<ScheduledRequest> scenario = ScenarioGenerator.generate(TrafficPattern.MIXED, 50, 10, 99);

        StatisticsReport first = runScenario(scenario, "direction-aware");
        StatisticsReport second = runScenario(scenario, "direction-aware");

        assertEquals(first, second);
    }

    @Test
    void differentStrategiesReallyBehaveDifferently() {
        List<ScheduledRequest> scenario = ScenarioGenerator.generate(TrafficPattern.MIXED, 40, 10, 7);

        StatisticsReport nearest = runScenario(scenario, "nearest");
        StatisticsReport leastBusy = runScenario(scenario, "least-busy");

        assertNotEquals(nearest, leastBusy);
    }

    @Test
    void scenarioGeneratorIsReproducibleAndValid() {
        List<ScheduledRequest> first = ScenarioGenerator.generate(TrafficPattern.MIXED, 30, 10, 5);
        List<ScheduledRequest> second = ScenarioGenerator.generate(TrafficPattern.MIXED, 30, 10, 5);
        List<ScheduledRequest> other = ScenarioGenerator.generate(TrafficPattern.MIXED, 30, 10, 6);

        assertEquals(first, second);
        assertNotEquals(first, other);
        assertEquals(30, first.size());
        for (int i = 0; i < first.size(); i++) {
            ScheduledRequest request = first.get(i);
            assertTrue(request.tick() >= 1 && request.tick() <= 30);
            assertTrue(request.origin() >= 0 && request.origin() < 10);
            assertTrue(request.destination() >= 0 && request.destination() < 10);
            assertNotEquals(request.origin(), request.destination());
            if (i > 0) {
                assertTrue(first.get(i - 1).tick() <= request.tick(), "sorted by tick");
            }
        }
    }

    @Test
    void rushHourPatternsUseTheLobby() {
        List<ScheduledRequest> morning = ScenarioGenerator.generate(TrafficPattern.MORNING, 200, 10, 1);
        List<ScheduledRequest> evening = ScenarioGenerator.generate(TrafficPattern.EVENING, 200, 10, 1);

        long fromLobby = morning.stream().filter(request -> request.origin() == 0).count();
        long toLobby = evening.stream().filter(request -> request.destination() == 0).count();

        assertTrue(fromLobby > 140, "morning rush starts at the lobby: " + fromLobby);
        assertTrue(toLobby > 140, "evening rush ends at the lobby: " + toLobby);
    }

    @Test
    void invalidRequestsAreRejected() {
        Simulation simulation = new Simulation(BuildingConfig.defaults(), DispatchStrategies.all().get(0));

        assertThrows(IllegalArgumentException.class, () -> simulation.requestRide(3, 3));
        assertThrows(IllegalArgumentException.class, () -> simulation.requestRide(-1, 3));
        assertThrows(IllegalArgumentException.class, () -> simulation.requestRide(3, 10));
        assertTrue(simulation.getPassengers().isEmpty());
    }

    @Test
    void scheduledRequestsArrivingDuringAFireAlarmAreRejected() {
        Simulation simulation = new Simulation(BuildingConfig.defaults(), DispatchStrategies.all().get(0));
        simulation.schedule(List.of(new ScheduledRequest(2, 1, 5), new ScheduledRequest(3, 4, 0)));

        simulation.activateFireAlarm();
        simulation.run(5);

        assertEquals(2, simulation.getRejectedRequests());
        assertTrue(simulation.getPassengers().isEmpty());
    }

    @Test
    void strategyComparisonRunsEveryStrategyOnTheSameScenario() {
        List<List<ScheduledRequest>> scenarios = List.of(
                ScenarioGenerator.generate(TrafficPattern.EVENING, 30, 10, 3),
                ScenarioGenerator.generate(TrafficPattern.EVENING, 30, 10, 4));

        List<StrategyComparison.Result> results =
                StrategyComparison.run(BuildingConfig.defaults(), scenarios, DispatchStrategies.all(), 10_000);

        assertEquals(DispatchStrategies.names(), results.stream().map(StrategyComparison.Result::strategy).toList());
        results.forEach(result -> {
            assertTrue(result.finished());
            assertEquals(2, result.runs());
            assertEquals(60, result.delivered());
        });
    }

    @Test
    void averagedComparisonMatchesTheSingleRuns() {
        List<ScheduledRequest> first = ScenarioGenerator.generate(TrafficPattern.MIXED, 25, 10, 1);
        List<ScheduledRequest> second = ScenarioGenerator.generate(TrafficPattern.MIXED, 25, 10, 2);
        List<DispatchStrategy> nearest = List.of(DispatchStrategies.byName("nearest").orElseThrow());

        StrategyComparison.Result averaged =
                StrategyComparison.run(BuildingConfig.defaults(), List.of(first, second), nearest, 10_000).get(0);

        double expectedWait = (runScenario(first, "nearest").averageWait() + runScenario(second, "nearest").averageWait()) / 2;
        assertEquals(expectedWait, averaged.averageWait(), 1e-9);
    }

    @Test
    void stateChangesAreReportedForEveryCar() {
        Simulation simulation = new Simulation(BuildingConfig.defaults(), DispatchStrategies.all().get(0));
        List<String> carsThatChangedState = new ArrayList<>();
        simulation.addObserver(event -> {
            if (event.type() == EventType.STATE_CHANGED && !carsThatChangedState.contains(event.elevatorId())) {
                carsThatChangedState.add(event.elevatorId());
            }
        });

        simulation.activateFireAlarm();

        assertEquals(List.of("A", "B", "C"), carsThatChangedState);
        assertFalse(simulation.isIdle(), "the recall has not finished yet");
    }

    private static StatisticsReport runScenario(List<ScheduledRequest> scenario, String strategyName) {
        Simulation simulation = new Simulation(BuildingConfig.defaults(),
                DispatchStrategies.byName(strategyName).orElseThrow());
        simulation.schedule(scenario);
        simulation.runUntilIdle(10_000);
        return simulation.getStatistics().report();
    }
}
