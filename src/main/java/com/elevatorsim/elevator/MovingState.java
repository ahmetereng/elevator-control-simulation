package com.elevatorsim.elevator;

import com.elevatorsim.core.Direction;

/**
 * Shared behaviour of {@link MovingUpState} and {@link MovingDownState}: travel one floor per
 * tick in a fixed direction and stop where a passenger or a hall call needs the car.
 */
abstract class MovingState implements ElevatorState {

    private final Direction travel;

    protected MovingState(Direction travel) {
        this.travel = travel;
    }

    @Override
    public void tick(Elevator elevator) {
        if (!elevator.hasTargetsBeyond(travel)) {
            // The plan changed while travelling (e.g. another car already picked our caller up).
            elevator.changeState(elevator.nextStateFromHere());
            return;
        }
        elevator.moveOneFloor(travel);
        if (elevator.shouldStopAtCurrentFloor()) {
            elevator.changeState(new DoorsOpenState());
        }
    }
}
