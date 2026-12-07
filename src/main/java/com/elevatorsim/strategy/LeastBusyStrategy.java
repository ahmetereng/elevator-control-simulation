package com.elevatorsim.strategy;

import com.elevatorsim.core.HallCall;
import com.elevatorsim.elevator.Elevator;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * <b>Strategy pattern – ConcreteStrategy.</b>
 * Load balancing: sends the car with the fewest floors still to visit; distance only breaks ties.
 * Spreads the work evenly, but may send a far-away car while a nearby one is almost free.
 */
public final class LeastBusyStrategy implements DispatchStrategy {

    @Override
    public String name() {
        return "least-busy";
    }

    @Override
    public String description() {
        return "Car with the fewest pending stops (load balancing); distance breaks ties";
    }

    @Override
    public Optional<Elevator> selectElevator(HallCall call, List<Elevator> candidates) {
        return candidates.stream()
                .min(Comparator.comparingInt(Elevator::getPendingStopCount)
                        .thenComparingInt(car -> Math.abs(car.getCurrentFloor() - call.floor()))
                        .thenComparing(Elevator::getId));
    }
}
