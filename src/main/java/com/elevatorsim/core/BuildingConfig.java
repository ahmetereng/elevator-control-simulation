package com.elevatorsim.core;

/**
 * Immutable description of the simulated building.
 *
 * @param floors        number of floors, numbered {@code 0} (lobby) to {@code floors - 1}
 * @param elevators     number of elevator cars, named A, B, C, ...
 * @param capacity      maximum number of passengers in one car
 * @param doorOpenTicks how many ticks the doors stay open after a stop
 */
public record BuildingConfig(int floors, int elevators, int capacity, int doorOpenTicks) {

    /** The ground floor; fire recall always returns the cars here. */
    public static final int LOBBY = 0;

    public BuildingConfig {
        if (floors < 2) {
            throw new IllegalArgumentException("A building needs at least 2 floors");
        }
        if (elevators < 1 || elevators > 26) {
            throw new IllegalArgumentException("The number of elevators must be between 1 and 26");
        }
        if (capacity < 1) {
            throw new IllegalArgumentException("Capacity must be at least 1");
        }
        if (doorOpenTicks < 1) {
            throw new IllegalArgumentException("Doors must stay open for at least 1 tick");
        }
    }

    /** 10 floors, 3 cars, 8 passengers per car, doors open for 2 ticks. */
    public static BuildingConfig defaults() {
        return new BuildingConfig(10, 3, 8, 2);
    }

    public int topFloor() {
        return floors - 1;
    }

    public boolean isValidFloor(int floor) {
        return floor >= LOBBY && floor <= topFloor();
    }
}
