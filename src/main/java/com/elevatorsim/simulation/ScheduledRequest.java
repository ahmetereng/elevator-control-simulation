package com.elevatorsim.simulation;

/**
 * A passenger request that will appear at a given tick.
 *
 * @param tick        when the passenger presses the hall button, relative to the moment the
 *                    request list is scheduled (1 = the next tick)
 * @param origin      floor the passenger waits on
 * @param destination floor the passenger wants to reach
 */
public record ScheduledRequest(int tick, int origin, int destination) {

    public ScheduledRequest {
        if (tick < 0) {
            throw new IllegalArgumentException("tick must not be negative");
        }
        if (origin == destination) {
            throw new IllegalArgumentException("origin and destination must differ");
        }
    }
}
