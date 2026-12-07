package com.elevatorsim.observer;

/**
 * <b>Observer pattern – Subject.</b>
 * Lets observers subscribe to and unsubscribe from a source of {@link ElevatorEvent}s.
 */
public interface ElevatorEventSource {

    /** Registers an observer. The observer immediately receives a {@link EventType#SNAPSHOT} event. */
    void addObserver(ElevatorObserver observer);

    void removeObserver(ElevatorObserver observer);
}
