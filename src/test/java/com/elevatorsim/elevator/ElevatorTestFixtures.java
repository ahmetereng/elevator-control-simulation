package com.elevatorsim.elevator;

import com.elevatorsim.core.Direction;
import com.elevatorsim.core.HallCall;
import com.elevatorsim.core.SimulationClock;

/**
 * Builds stand-alone cars in a chosen position for strategy tests. Lives in the elevator
 * package so it can use the package-private state toolbox.
 */
public final class ElevatorTestFixtures {

    private ElevatorTestFixtures() {
    }

    /**
     * A car in a 0..9 building at {@code floor}, moving in {@code direction}
     * (or idle for {@link Direction#NONE}), with the given hall calls assigned.
     */
    public static Elevator carAt(String id, int floor, Direction direction, HallCall... calls) {
        Elevator car = new Elevator(id, 0, 9, 8, 2, new SimulationClock());
        while (car.getCurrentFloor() < floor) {
            car.moveOneFloor(Direction.UP);
        }
        for (HallCall call : calls) {
            car.assignHallCall(call);
        }
        car.updateDirection(direction);
        if (direction == Direction.UP) {
            car.changeState(new MovingUpState());
        } else if (direction == Direction.DOWN) {
            car.changeState(new MovingDownState());
        }
        return car;
    }
}
