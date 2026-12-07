package com.elevatorsim.elevator;

/**
 * <b>State pattern – ConcreteState.</b>
 * The car stands still with its doors closed and waits for work.
 */
final class IdleState implements ElevatorState {

    @Override
    public String name() {
        return "IDLE";
    }

    @Override
    public void tick(Elevator elevator) {
        if (!elevator.hasTargets()) {
            return;
        }
        if (elevator.hasTargetAtCurrentFloor()) {
            elevator.changeState(new DoorsOpenState());
        } else {
            elevator.changeState(elevator.nextStateFromHere());
        }
    }

    @Override
    public boolean isResting(Elevator elevator) {
        return !elevator.hasTargets();
    }
}
