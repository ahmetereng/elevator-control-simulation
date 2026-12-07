package com.elevatorsim.core;

/**
 * A person who wants to travel from one floor to another.
 * Records the tick of every milestone so waiting and travel times can be measured.
 */
public final class Passenger {

    /** Lifecycle of a passenger inside the simulation. */
    public enum Status { WAITING, RIDING, DELIVERED, EVACUATED, CANCELLED }

    private final int id;
    private final int origin;
    private final int destination;
    private final int requestTick;

    private Status status = Status.WAITING;
    private int pickupTick = -1;
    private int endTick = -1;

    public Passenger(int id, int origin, int destination, int requestTick) {
        if (origin == destination) {
            throw new IllegalArgumentException("Origin and destination must be different floors");
        }
        this.id = id;
        this.origin = origin;
        this.destination = destination;
        this.requestTick = requestTick;
    }

    /** The hall button this passenger presses. */
    public Direction direction() {
        return Direction.between(origin, destination);
    }

    public void board(int tick) {
        requireStatus(Status.WAITING);
        status = Status.RIDING;
        pickupTick = tick;
    }

    public void alight(int tick) {
        requireStatus(Status.RIDING);
        status = Status.DELIVERED;
        endTick = tick;
    }

    /** Leaves the car at the lobby because of a fire alarm. */
    public void evacuate(int tick) {
        requireStatus(Status.RIDING);
        status = Status.EVACUATED;
        endTick = tick;
    }

    /** Gives up waiting (the hall calls were cancelled by a fire alarm). */
    public void cancel(int tick) {
        requireStatus(Status.WAITING);
        status = Status.CANCELLED;
        endTick = tick;
    }

    /** Ticks spent waiting at the origin floor before boarding. */
    public int waitTime() {
        if (pickupTick < 0) {
            throw new IllegalStateException(this + " has not boarded yet");
        }
        return pickupTick - requestTick;
    }

    /** Ticks spent inside the car. */
    public int rideTime() {
        requireStatus(Status.DELIVERED);
        return endTick - pickupTick;
    }

    /** Ticks from pressing the hall button until arriving at the destination. */
    public int journeyTime() {
        requireStatus(Status.DELIVERED);
        return endTick - requestTick;
    }

    public int getId() {
        return id;
    }

    public int getOrigin() {
        return origin;
    }

    public int getDestination() {
        return destination;
    }

    public int getRequestTick() {
        return requestTick;
    }

    public Status getStatus() {
        return status;
    }

    private void requireStatus(Status expected) {
        if (status != expected) {
            throw new IllegalStateException(this + " is " + status + " (expected " + expected + ")");
        }
    }

    @Override
    public String toString() {
        return "P" + id + "(" + origin + "->" + destination + ")";
    }
}
