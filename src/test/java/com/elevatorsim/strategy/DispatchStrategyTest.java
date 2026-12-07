package com.elevatorsim.strategy;

import com.elevatorsim.core.Direction;
import com.elevatorsim.core.HallCall;
import com.elevatorsim.elevator.Elevator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static com.elevatorsim.elevator.ElevatorTestFixtures.carAt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Strategy pattern: dispatching algorithms")
class DispatchStrategyTest {

    private static String choose(DispatchStrategy strategy, HallCall call, Elevator... cars) {
        return strategy.selectElevator(call, List.of(cars)).orElseThrow().getId();
    }

    @Test
    void nearestPicksTheClosestCar() {
        Elevator a = carAt("A", 0, Direction.NONE);
        Elevator b = carAt("B", 6, Direction.NONE);
        Elevator c = carAt("C", 9, Direction.NONE);

        assertEquals("B", choose(new NearestElevatorStrategy(), new HallCall(5, Direction.UP), a, b, c));
    }

    @Test
    void nearestBreaksTiesAlphabetically() {
        Elevator a = carAt("A", 2, Direction.NONE);
        Elevator b = carAt("B", 6, Direction.NONE);

        assertEquals("A", choose(new NearestElevatorStrategy(), new HallCall(4, Direction.UP), b, a));
    }

    @Test
    void leastBusyPrefersAnIdleCarOverABusyOneNearby() {
        Elevator busy = carAt("A", 5, Direction.UP,
                new HallCall(7, Direction.DOWN), new HallCall(8, Direction.DOWN), new HallCall(9, Direction.DOWN));
        Elevator free = carAt("B", 0, Direction.NONE);
        HallCall call = new HallCall(4, Direction.UP);

        assertEquals("A", choose(new NearestElevatorStrategy(), call, busy, free));
        assertEquals("B", choose(new LeastBusyStrategy(), call, busy, free));
    }

    @Test
    void directionAwarePrefersACarComingTowardsTheCaller() {
        // A is only one floor away but is heading down to the lobby; B is further away but coming up.
        Elevator movingAway = carAt("A", 5, Direction.DOWN, new HallCall(0, Direction.UP));
        Elevator comingUp = carAt("B", 2, Direction.UP, new HallCall(8, Direction.DOWN));
        HallCall call = new HallCall(6, Direction.UP);

        assertEquals("A", choose(new NearestElevatorStrategy(), call, movingAway, comingUp));
        assertEquals("B", choose(new DirectionAwareStrategy(), call, movingAway, comingUp));
    }

    @Test
    void directionAwareEstimateFollowsTheSweep() {
        Elevator idle = carAt("A", 0, Direction.NONE);
        Elevator onTheWay = carAt("B", 2, Direction.UP, new HallCall(8, Direction.DOWN));
        Elevator movingAway = carAt("C", 5, Direction.DOWN, new HallCall(0, Direction.UP));
        HallCall call = new HallCall(6, Direction.UP);

        assertEquals(6, DirectionAwareStrategy.estimatedArrivalTicks(idle, call));
        assertEquals(4 + 3, DirectionAwareStrategy.estimatedArrivalTicks(onTheWay, call));       // 1 stop * 3 ticks
        assertEquals(5 + 6 + 3, DirectionAwareStrategy.estimatedArrivalTicks(movingAway, call)); // down to 0, back up to 6
    }

    @Test
    void catalogueFindsStrategiesByName() {
        assertTrue(DispatchStrategies.byName("nearest").isPresent());
        assertTrue(DispatchStrategies.byName("LEAST-BUSY").isPresent());
        assertTrue(DispatchStrategies.byName("direction-aware").isPresent());
        assertTrue(DispatchStrategies.byName("random").isEmpty());
        assertEquals(3, new HashSet<>(DispatchStrategies.names()).size());
    }
}
