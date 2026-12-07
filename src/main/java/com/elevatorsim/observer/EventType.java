package com.elevatorsim.observer;

/** Kinds of changes an elevator car reports to its observers. */
public enum EventType {
    /** Sent once to a newly attached observer so it can show the current situation. */
    SNAPSHOT,
    STATE_CHANGED,
    DIRECTION_CHANGED,
    MOVED,
    DOORS_OPENED,
    DOORS_CLOSED,
    PASSENGER_BOARDED,
    PASSENGER_ALIGHTED,
    PASSENGER_EVACUATED,
    HALL_CALL_ASSIGNED,
    HALL_CALL_CANCELLED
}
