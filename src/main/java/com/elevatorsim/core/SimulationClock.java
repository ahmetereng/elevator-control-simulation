package com.elevatorsim.core;

/**
 * Discrete simulation time. One tick is the time a car needs to travel one floor.
 * A single clock instance is shared by every component of one simulation
 * (it is passed in, not a global singleton, so several simulations can run side by side).
 */
public final class SimulationClock {

    private int now;

    public int now() {
        return now;
    }

    /** Moves time forward by one tick and returns the new time. */
    public int advance() {
        return ++now;
    }
}
