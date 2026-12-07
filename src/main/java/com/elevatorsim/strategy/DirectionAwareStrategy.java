package com.elevatorsim.strategy;

import com.elevatorsim.core.Direction;
import com.elevatorsim.core.HallCall;
import com.elevatorsim.elevator.Elevator;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.SortedSet;

/**
 * <b>Strategy pattern – ConcreteStrategy.</b>
 * Estimates how many ticks each car needs to reach the caller, taking the car's current sweep
 * into account (cars follow the LOOK rule: they finish their direction before turning around),
 * and sends the car with the lowest estimate.
 *
 * <ul>
 *   <li>idle car: distance to the caller</li>
 *   <li>car already heading towards the caller in the caller's direction: distance to the caller</li>
 *   <li>any other car: distance to the end of its sweep plus the way back to the caller</li>
 * </ul>
 * Every pending stop adds the time the doors stay open.
 */
public final class DirectionAwareStrategy implements DispatchStrategy {

    @Override
    public String name() {
        return "direction-aware";
    }

    @Override
    public String description() {
        return "Lowest estimated arrival time, following each car's current sweep (LOOK)";
    }

    @Override
    public Optional<Elevator> selectElevator(HallCall call, List<Elevator> candidates) {
        return candidates.stream()
                .min(Comparator.comparingInt((Elevator car) -> estimatedArrivalTicks(car, call))
                        .thenComparing(Elevator::getId));
    }

    /** Estimated ticks until {@code car} can pick up the people behind {@code call}. */
    static int estimatedArrivalTicks(Elevator car, HallCall call) {
        int here = car.getCurrentFloor();
        int target = call.floor();
        Direction moving = car.getDirection();
        int stopPenalty = car.getPendingStopCount() * (car.getDoorOpenTicks() + 1);

        if (moving == Direction.NONE) {
            return Math.abs(target - here) + stopPenalty;
        }
        boolean ahead = moving == Direction.UP ? target > here : target < here;
        if (ahead && call.direction() == moving) {
            return Math.abs(target - here) + stopPenalty;
        }
        int turnFloor = endOfSweep(car, moving);
        return Math.abs(turnFloor - here) + Math.abs(turnFloor - target) + stopPenalty;
    }

    private static int endOfSweep(Elevator car, Direction moving) {
        SortedSet<Integer> targets = car.getTargetFloors();
        int here = car.getCurrentFloor();
        if (targets.isEmpty()) {
            return here;
        }
        return moving == Direction.UP ? Math.max(here, targets.last()) : Math.min(here, targets.first());
    }
}
