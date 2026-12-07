package com.elevatorsim.mediator;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.core.Direction;
import com.elevatorsim.core.HallCall;
import com.elevatorsim.core.Passenger;
import com.elevatorsim.elevator.Elevator;
import com.elevatorsim.observer.ElevatorEvent;
import com.elevatorsim.observer.EventType;
import com.elevatorsim.simulation.Simulation;
import com.elevatorsim.strategy.FixedChoiceStrategy;
import com.elevatorsim.strategy.NearestElevatorStrategy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Mediator pattern: the group controller coordinates cars and floor panels")
class ElevatorControllerTest {

    private static final BuildingConfig TWO_CARS = new BuildingConfig(10, 2, 8, 2);

    @Test
    void hallCallIsAssignedToTheCarChosenByTheStrategy() {
        Simulation simulation = new Simulation(TWO_CARS, new FixedChoiceStrategy("B"));

        simulation.requestRide(5, 9);

        HallCall call = new HallCall(5, Direction.UP);
        assertEquals("B", simulation.getController().assignedElevator(call).orElseThrow().getId());
        assertTrue(simulation.getElevator("B").getAssignedHallCalls().contains(call));
        assertTrue(simulation.getElevator("A").getAssignedHallCalls().isEmpty());
        assertTrue(simulation.getFloorPanels().get(5).isLit(Direction.UP));
    }

    @Test
    void pressingALitButtonAgainDoesNotSendASecondCar() {
        Simulation simulation = new Simulation(TWO_CARS, new NearestElevatorStrategy());
        List<ElevatorEvent> assignments = new ArrayList<>();
        simulation.addObserver(event -> {
            if (event.type() == EventType.HALL_CALL_ASSIGNED) {
                assignments.add(event);
            }
        });

        simulation.requestRide(6, 9);
        simulation.requestRide(6, 8);

        assertEquals(1, assignments.size());
        assertEquals(2, simulation.getFloorPanels().get(6).waitingCount(Direction.UP));
        simulation.runUntilIdle(100);
        assertEquals(2, simulation.countPassengers(Passenger.Status.DELIVERED));
    }

    @Test
    void carThatPicksUpAnotherCarsCallerCallsTheOtherCarOff() {
        FixedChoiceStrategy strategy = new FixedChoiceStrategy("A");
        Simulation simulation = new Simulation(TWO_CARS, strategy);
        List<String> cancelledFor = new ArrayList<>();
        List<String> boardedInto = new ArrayList<>();
        simulation.addObserver(event -> {
            if (event.type() == EventType.HALL_CALL_CANCELLED) {
                cancelledFor.add(event.elevatorId());
            } else if (event.type() == EventType.PASSENGER_BOARDED && event.passenger().getOrigin() == 5) {
                boardedInto.add(event.elevatorId());
            }
        });

        Passenger first = simulation.requestRide(0, 5);    // car A takes the first passenger to floor 5
        simulation.run(5);                                 // A is on its way up
        strategy.choose("B");
        Passenger second = simulation.requestRide(5, 8);   // B is sent to floor 5
        assertTrue(simulation.getElevator("B").getAssignedHallCalls().contains(new HallCall(5, Direction.UP)));

        simulation.runUntilIdle(100);

        assertEquals(Passenger.Status.DELIVERED, first.getStatus());
        assertEquals(Passenger.Status.DELIVERED, second.getStatus());
        assertEquals(List.of("A"), boardedInto, "A stopped at floor 5 anyway and took the caller");
        assertEquals(List.of("B"), cancelledFor, "the mediator called B off");
        assertTrue(simulation.getElevator("B").getFloorsTravelled() < 5, "B turned around early");
    }

    @Test
    void fullCarLeavesPeopleBehindAndTheCallIsDispatchedAgain() {
        BuildingConfig tinyCars = new BuildingConfig(10, 2, 1, 2);
        Simulation simulation = new Simulation(tinyCars, new FixedChoiceStrategy("A"));
        Passenger first = simulation.requestRide(0, 5);
        Passenger second = simulation.requestRide(0, 6);   // same button, already lit

        simulation.tick();                                  // A opens at the lobby; only one person fits

        Elevator carA = simulation.getElevator("A");
        assertEquals(1, carA.getPassengerCount());
        assertEquals(Passenger.Status.WAITING, second.getStatus());
        assertTrue(simulation.getFloorPanels().get(0).isLit(Direction.UP), "the button stays lit");
        assertTrue(simulation.getController().getPendingCalls().contains(new HallCall(0, Direction.UP)));

        simulation.tick();                                  // pending call goes to B, the only car with room

        assertEquals(Passenger.Status.RIDING, second.getStatus());
        assertEquals(1, simulation.getElevator("B").getPassengerCount());
        simulation.runUntilIdle(100);
        assertEquals(Passenger.Status.DELIVERED, first.getStatus());
        assertEquals(Passenger.Status.DELIVERED, second.getStatus());
    }

    @Test
    void carWithOpenDoorsTakesLateArrivalsGoingItsWay() {
        FixedChoiceStrategy strategy = new FixedChoiceStrategy("A");
        Simulation simulation = new Simulation(TWO_CARS, strategy);
        simulation.requestRide(0, 7);
        simulation.tick();                                  // A is at the lobby with open doors, going up
        strategy.choose("B");                               // the strategy would now pick B...

        Passenger late = simulation.requestRide(0, 4);

        HallCall call = new HallCall(0, Direction.UP);
        assertEquals("A", simulation.getController().assignedElevator(call).orElseThrow().getId(),
                "...but the mediator simply holds A's doors");
        simulation.tick();
        assertEquals(Passenger.Status.RIDING, late.getStatus());
        assertEquals(2, simulation.getElevator("A").getPassengerCount());
    }

    @Test
    void strategyCanBeSwappedAtRuntime() {
        Simulation simulation = new Simulation(TWO_CARS, new FixedChoiceStrategy("A"));
        simulation.requestRide(4, 9);

        simulation.getController().setStrategy(new FixedChoiceStrategy("B"));
        simulation.requestRide(6, 9);

        ElevatorController controller = simulation.getController();
        assertEquals("A", controller.assignedElevator(new HallCall(4, Direction.UP)).orElseThrow().getId());
        assertEquals("B", controller.assignedElevator(new HallCall(6, Direction.UP)).orElseThrow().getId());
        assertEquals("fixed-B", controller.getStrategy().name());
    }

    @Test
    void fireAlarmCancelsEveryCallAndRecallsEveryCar() {
        Simulation simulation = new Simulation(BuildingConfig.defaults(), new NearestElevatorStrategy());
        simulation.requestRide(0, 9);
        simulation.requestRide(3, 7);
        simulation.run(6);
        simulation.requestRide(8, 1);

        simulation.activateFireAlarm();

        ElevatorController controller = simulation.getController();
        assertTrue(controller.isFireAlarmActive());
        simulation.getElevators().forEach(car -> assertEquals("EMERGENCY", car.getStateName()));
        simulation.getFloorPanels().forEach(panel -> {
            assertFalse(panel.isLit(Direction.UP));
            assertFalse(panel.isLit(Direction.DOWN));
        });

        simulation.runUntilIdle(50);

        simulation.getElevators().forEach(car -> {
            assertEquals(0, car.getCurrentFloor());
            assertEquals(0, car.getPassengerCount());
        });
        assertTrue(controller.isQuiescent());
    }
}
