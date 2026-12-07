package com.elevatorsim.elevator;

/**
 * <b>State pattern – State.</b>
 * Encapsulates the behaviour of an {@link Elevator} that depends on what the car is currently
 * doing. Instead of one large {@code switch} over a status field inside {@code Elevator},
 * every situation is a small class, and transitions are explicit calls to
 * {@code elevator.changeState(...)}.
 *
 * <pre>
 *   IDLE ──request──► MOVING_UP / MOVING_DOWN ──stop──► DOORS_OPEN ──doors close──► MOVING_* or IDLE
 *     any state ──fire alarm──► EMERGENCY ──alarm cleared──► IDLE
 * </pre>
 */
public interface ElevatorState {

    /** Name shown in logs and on the console, e.g. {@code MOVING_UP}. */
    String name();

    /** Entry action, executed right after the car switched to this state. */
    default void onEnter(Elevator elevator) {
    }

    /** What the car does during one simulation tick in this state. */
    void tick(Elevator elevator);

    /** May the mediator send this car to new hall calls? */
    default boolean acceptsHallCalls() {
        return true;
    }

    /** Has the car finished everything it can do in this state? */
    default boolean isResting(Elevator elevator) {
        return false;
    }

    /** Reaction to a fire alarm. By default every state starts the fire recall. */
    default void onFireAlarm(Elevator elevator) {
        elevator.changeState(new EmergencyState());
    }

    /** Reaction to the fire alarm being cleared. Only the emergency state cares. */
    default void onAlarmCleared(Elevator elevator) {
    }
}
