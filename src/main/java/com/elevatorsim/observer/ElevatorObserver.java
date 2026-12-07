package com.elevatorsim.observer;

/**
 * <b>Observer pattern – Observer.</b>
 * Anything that wants to react to elevator changes (floor displays, the statistics
 * collector, the web event feed, tests...) implements this single method.
 */
@FunctionalInterface
public interface ElevatorObserver {

    void onElevatorEvent(ElevatorEvent event);
}
