package com.elevatorsim.strategy;

import com.elevatorsim.core.HallCall;
import com.elevatorsim.elevator.Elevator;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * <b>Strategy pattern – ConcreteStrategy.</b>
 * Sends the car that is physically closest to the caller. Simple and intuitive, but it ignores
 * which way the car is going: a car one floor away that is moving away may be chosen over a
 * car three floors away that is coming towards the caller.
 */
public final class NearestElevatorStrategy implements DispatchStrategy {

    @Override
    public String name() {
        return "nearest";
    }

    @Override
    public String description() {
        return "Closest car by floor distance; ignores direction and workload";
    }

    @Override
    public Optional<Elevator> selectElevator(HallCall call, List<Elevator> candidates) {
        return candidates.stream()
                .min(Comparator.comparingInt((Elevator car) -> Math.abs(car.getCurrentFloor() - call.floor()))
                        .thenComparing(Elevator::getId));
    }
}
