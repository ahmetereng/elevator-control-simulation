package com.elevatorsim.observer;

import com.elevatorsim.core.Direction;
import com.elevatorsim.core.Passenger;

/**
 * Immutable notification pushed from an elevator (the subject) to its observers.
 * It carries a full snapshot of the car, so observers never need a reference back
 * to the {@code Elevator} class (push model).
 *
 * @param type       what happened
 * @param tick       simulation time of the change
 * @param elevatorId car name, e.g. "A"
 * @param floor      floor the car is at after the change
 * @param direction  travel direction after the change
 * @param stateName  name of the car's current state, e.g. "MOVING_UP"
 * @param load       passengers inside the car after the change
 * @param passenger  passenger involved, or {@code null} for car-only events
 * @param detail     human readable description for logs
 */
public record ElevatorEvent(EventType type,
                            int tick,
                            String elevatorId,
                            int floor,
                            Direction direction,
                            String stateName,
                            int load,
                            Passenger passenger,
                            String detail) {
}
