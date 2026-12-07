package com.elevatorsim.elevator;

/**
 * <b>State pattern – ConcreteState.</b>
 * The car has stopped at a floor: passengers get off and on, then the doors close after
 * {@link Elevator#getDoorOpenTicks()} ticks. If more people going the same way arrive while the
 * doors are open, the doors are held open for them.
 */
final class DoorsOpenState implements ElevatorState {

    private int ticksRemaining;

    @Override
    public String name() {
        return "DOORS_OPEN";
    }

    @Override
    public void onEnter(Elevator elevator) {
        ticksRemaining = elevator.getDoorOpenTicks();
        elevator.openDoorsAndServe();
    }

    @Override
    public void tick(Elevator elevator) {
        if (elevator.hasBoardableCallHere()) {
            elevator.boardLateArrivals();
            ticksRemaining = elevator.getDoorOpenTicks();
            return;
        }
        ticksRemaining--;
        if (ticksRemaining > 0) {
            return;
        }
        elevator.closeDoors();
        elevator.changeState(elevator.nextStateFromHere());
    }
}
