package com.elevatorsim.strategy;

import com.elevatorsim.core.HallCall;
import com.elevatorsim.elevator.Elevator;

import java.util.List;
import java.util.Optional;

/**
 * Test double: always sends the car with the configured name if it is a candidate,
 * otherwise the first candidate. Lets mediator tests decide exactly which car goes where.
 */
public final class FixedChoiceStrategy implements DispatchStrategy {

    private String preferredId;

    public FixedChoiceStrategy(String preferredId) {
        this.preferredId = preferredId;
    }

    public void choose(String id) {
        this.preferredId = id;
    }

    @Override
    public String name() {
        return "fixed-" + preferredId;
    }

    @Override
    public String description() {
        return "test double";
    }

    @Override
    public Optional<Elevator> selectElevator(HallCall call, List<Elevator> candidates) {
        return candidates.stream()
                .filter(car -> car.getId().equals(preferredId))
                .findFirst()
                .or(() -> candidates.stream().findFirst());
    }
}
