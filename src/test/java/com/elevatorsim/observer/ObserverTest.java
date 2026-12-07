package com.elevatorsim.observer;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.simulation.Simulation;
import com.elevatorsim.strategy.NearestElevatorStrategy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Observer pattern: displays and statistics react to elevator events")
class ObserverTest {

    private static final BuildingConfig ONE_CAR = new BuildingConfig(10, 1, 8, 2);

    @Test
    void everyFloorDisplayShowsEveryCarFromTheStart() {
        Simulation simulation = new Simulation(BuildingConfig.defaults(), new NearestElevatorStrategy());

        simulation.getFloorDisplays().forEach(display -> {
            assertEquals("0-", display.indicatorFor("A"));
            assertEquals("0-", display.indicatorFor("B"));
            assertEquals("0-", display.indicatorFor("C"));
        });
    }

    @Test
    void displaysFollowTheCarAndAnnounceItsArrival() {
        Simulation simulation = new Simulation(ONE_CAR, new NearestElevatorStrategy());
        FloorDisplay floorThree = simulation.getFloorDisplays().get(3);
        FloorDisplay floorSeven = simulation.getFloorDisplays().get(7);
        simulation.requestRide(3, 6);

        simulation.run(2);
        assertEquals("1^", floorThree.indicatorFor("A"));

        simulation.run(2);
        assertEquals("HERE^", floorThree.indicatorFor("A"));
        assertEquals("3^", floorSeven.indicatorFor("A"));
    }

    @Test
    void displaysShowFireDuringTheRecall() {
        Simulation simulation = new Simulation(ONE_CAR, new NearestElevatorStrategy());

        simulation.activateFireAlarm();

        simulation.getFloorDisplays().forEach(display -> assertEquals("FIRE", display.indicatorFor("A")));
    }

    @Test
    void removedObserverReceivesNoMoreEvents() {
        Simulation simulation = new Simulation(ONE_CAR, new NearestElevatorStrategy());
        List<ElevatorEvent> received = new ArrayList<>();
        ElevatorObserver observer = received::add;
        simulation.addObserver(observer);
        assertEquals(1, received.size(), "a new observer gets one snapshot");

        simulation.removeObserver(observer);
        simulation.requestRide(0, 5);
        simulation.runUntilIdle(50);

        assertEquals(1, received.size());
    }

    @Test
    void statisticsAreComputedFromEventsOnly() {
        Simulation simulation = new Simulation(ONE_CAR, new NearestElevatorStrategy());
        simulation.requestRide(3, 6);

        simulation.runUntilIdle(100);

        StatisticsReport report = simulation.getStatistics().report();
        assertEquals(1, report.boarded());
        assertEquals(1, report.delivered());
        assertEquals(4.0, report.averageWait());
        assertEquals(4, report.maxWait());
        assertEquals(5.0, report.averageRide());
        assertEquals(9.0, report.averageJourney());
        assertEquals(6, report.floorsTravelled());
        assertEquals(Map.of("A", 6), report.floorsByElevator());
    }

    @Test
    void statisticsCountEvacuations() {
        Simulation simulation = new Simulation(ONE_CAR, new NearestElevatorStrategy());
        simulation.requestRide(0, 9);
        simulation.run(6);

        simulation.activateFireAlarm();
        simulation.runUntilIdle(50);

        StatisticsReport report = simulation.getStatistics().report();
        assertEquals(1, report.evacuated());
        assertEquals(0, report.delivered());
    }
}
