package com.elevatorsim.elevator;

import com.elevatorsim.core.Direction;

/**
 * <b>State pattern – ConcreteState.</b>
 * Fire recall: the car ignores every request, drives straight to the lobby, lets everybody out
 * and keeps its doors open until the alarm is cleared.
 */
final class EmergencyState implements ElevatorState {

    private boolean recallComplete;

    @Override
    public String name() {
        return "EMERGENCY";
    }

    @Override
    public void onEnter(Elevator elevator) {
        elevator.dropAllRequests();
        elevator.updateDirection(Direction.between(elevator.getCurrentFloor(), elevator.getMinFloor()));
    }

    @Override
    public void tick(Elevator elevator) {
        int lobby = elevator.getMinFloor();
        if (elevator.getCurrentFloor() != lobby) {
            elevator.moveOneFloor(Direction.between(elevator.getCurrentFloor(), lobby));
        }
        if (elevator.getCurrentFloor() == lobby && !recallComplete) {
            elevator.updateDirection(Direction.NONE);
            elevator.evacuatePassengers();
            recallComplete = true;
        }
    }

    @Override
    public boolean acceptsHallCalls() {
        return false;
    }

    @Override
    public boolean isResting(Elevator elevator) {
        return recallComplete;
    }

    @Override
    public void onFireAlarm(Elevator elevator) {
        // Already recalling: a second alarm changes nothing.
    }

    @Override
    public void onAlarmCleared(Elevator elevator) {
        if (recallComplete) {
            elevator.closeDoors();
        }
        elevator.restoreCabinStops();
        elevator.updateDirection(Direction.NONE);
        elevator.changeState(new IdleState());
    }
}
