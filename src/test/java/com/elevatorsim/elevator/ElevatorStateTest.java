package com.elevatorsim.elevator;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.core.Direction;
import com.elevatorsim.core.Passenger;
import com.elevatorsim.observer.EventType;
import com.elevatorsim.simulation.Simulation;
import com.elevatorsim.strategy.NearestElevatorStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("State pattern: elevator lifecycle")
class ElevatorStateTest {

    private static final BuildingConfig ONE_CAR = new BuildingConfig(10, 1, 8, 2);

    private Simulation simulation;
    private Elevator car;
    private final List<String> transitions = new ArrayList<>();
    private final List<Integer> doorOpenings = new ArrayList<>();

    @BeforeEach
    void setUp() {
        simulation = new Simulation(ONE_CAR, new NearestElevatorStrategy());
        car = simulation.getElevator("A");
        car.addObserver(event -> {
            if (event.type() == EventType.STATE_CHANGED) {
                transitions.add(event.detail());
            } else if (event.type() == EventType.DOORS_OPENED) {
                doorOpenings.add(event.floor());
            }
        });
    }

    @Test
    void newCarIsIdleAtTheLobby() {
        assertEquals("IDLE", car.getStateName());
        assertEquals(0, car.getCurrentFloor());
        assertEquals(Direction.NONE, car.getDirection());
        assertTrue(car.isResting());
    }

    @Test
    void idleCarStartsMovingUpWhenCalledFromAbove() {
        simulation.requestRide(5, 7);

        simulation.tick();
        assertEquals("MOVING_UP", car.getStateName());
        assertEquals(0, car.getCurrentFloor(), "the first tick only starts the car");

        simulation.tick();
        assertEquals(1, car.getCurrentFloor());
    }

    @Test
    void fullTripFollowsTheExpectedLifecycleAndTiming() {
        Passenger passenger = simulation.requestRide(3, 6);

        simulation.runUntilIdle(100);

        assertEquals(Passenger.Status.DELIVERED, passenger.getStatus());
        assertEquals(4, passenger.waitTime());     // start + 3 floors
        assertEquals(5, passenger.rideTime());     // 2 door ticks + start + 3 floors - 1 (arrival tick)
        assertEquals(9, passenger.journeyTime());
        assertEquals(List.of(
                "IDLE -> MOVING_UP",
                "MOVING_UP -> DOORS_OPEN",
                "DOORS_OPEN -> MOVING_UP",
                "MOVING_UP -> DOORS_OPEN",
                "DOORS_OPEN -> IDLE"), transitions);
        assertEquals(6, car.getFloorsTravelled());
        assertTrue(car.isResting());
    }

    @Test
    void carOpensItsDoorsAtOnceWhenCalledOnItsOwnFloor() {
        Passenger passenger = simulation.requestRide(0, 4);

        simulation.tick();

        assertEquals("DOORS_OPEN", car.getStateName());
        assertEquals(Passenger.Status.RIDING, passenger.getStatus());
        assertEquals(Direction.UP, car.getDirection());
    }

    @Test
    void carFinishesItsSweepBeforeTurningAround() {
        Passenger goingUp = simulation.requestRide(0, 8);
        simulation.run(3);                                       // doors close, car starts upwards
        Passenger goingDown = simulation.requestRide(2, 0);      // below the car, opposite direction

        simulation.runUntilIdle(200);

        assertEquals(Passenger.Status.DELIVERED, goingUp.getStatus());
        assertEquals(Passenger.Status.DELIVERED, goingDown.getStatus());
        assertEquals(List.of(0, 8, 2, 0), doorOpenings, "floor 2 is skipped on the way up (LOOK)");
        int pickedUpAt = goingDown.getRequestTick() + goingDown.waitTime();
        int firstArrivedAt = goingUp.getRequestTick() + goingUp.journeyTime();
        assertTrue(pickedUpAt > firstArrivedAt);
    }

    @Test
    void fireAlarmRecallsTheCarToTheLobbyAndEvacuatesTheRiders() {
        Passenger rider = simulation.requestRide(0, 9);
        simulation.run(7);
        assertEquals("MOVING_UP", car.getStateName());
        assertEquals(4, car.getCurrentFloor());
        Passenger waiting = simulation.requestRide(6, 2);

        int cancelled = simulation.activateFireAlarm();

        assertEquals(1, cancelled);
        assertEquals(Passenger.Status.CANCELLED, waiting.getStatus());
        assertEquals("EMERGENCY", car.getStateName());
        assertFalse(car.isAvailableForDispatch());
        assertTrue(car.getAssignedHallCalls().isEmpty());
        assertThrows(IllegalStateException.class, () -> simulation.requestRide(1, 5));

        simulation.runUntilIdle(50);

        assertEquals(0, car.getCurrentFloor());
        assertEquals(Passenger.Status.EVACUATED, rider.getStatus());
        assertEquals(0, car.getPassengerCount());
        assertEquals("EMERGENCY", car.getStateName());
        assertTrue(car.isResting());
    }

    @Test
    void carReturnsToNormalServiceAfterTheAlarmIsCleared() {
        simulation.activateFireAlarm();
        simulation.runUntilIdle(20);

        simulation.clearFireAlarm();

        assertEquals("IDLE", car.getStateName());
        assertTrue(car.isAvailableForDispatch());
        Passenger passenger = simulation.requestRide(0, 3);
        simulation.runUntilIdle(50);
        assertEquals(Passenger.Status.DELIVERED, passenger.getStatus());
    }

    @Test
    void ridersStillReachTheirFloorWhenTheAlarmIsClearedDuringTheRecall() {
        Passenger rider = simulation.requestRide(0, 9);
        simulation.run(7);                    // floor 4, going up
        simulation.activateFireAlarm();
        simulation.tick();                    // recall: back to floor 3

        simulation.clearFireAlarm();
        simulation.runUntilIdle(100);

        assertEquals(Passenger.Status.DELIVERED, rider.getStatus());
        assertEquals(9, car.getCurrentFloor());
    }

    @Test
    void secondFireAlarmIsIgnored() {
        simulation.activateFireAlarm();
        int transitionsAfterFirstAlarm = transitions.size();

        car.fireAlarm();

        assertEquals(transitionsAfterFirstAlarm, transitions.size());
        assertEquals("EMERGENCY", car.getStateName());
    }
}
