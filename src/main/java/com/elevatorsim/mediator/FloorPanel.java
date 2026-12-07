package com.elevatorsim.mediator;

import com.elevatorsim.core.Direction;
import com.elevatorsim.core.Passenger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * <b>Mediator pattern – ConcreteColleague.</b>
 * The pair of up/down buttons on one floor, together with the queue of people waiting there.
 * When a button lights up the panel tells the mediator; it has no idea which car will come.
 */
public final class FloorPanel {

    private final int floor;
    private final ElevatorMediator mediator;
    private final Map<Direction, Deque<Passenger>> waiting = new EnumMap<>(Direction.class);
    private final Set<Direction> litButtons = EnumSet.noneOf(Direction.class);

    public FloorPanel(int floor, ElevatorMediator mediator) {
        this.floor = floor;
        this.mediator = Objects.requireNonNull(mediator, "mediator");
        waiting.put(Direction.UP, new ArrayDeque<>());
        waiting.put(Direction.DOWN, new ArrayDeque<>());
    }

    /** A passenger arrives at this floor and presses the button for their direction. */
    public void press(Passenger passenger) {
        if (passenger.getOrigin() != floor) {
            throw new IllegalArgumentException(passenger + " is not on floor " + floor);
        }
        Direction direction = passenger.direction();
        waiting.get(direction).addLast(passenger);
        if (litButtons.add(direction)) {
            mediator.hallCallRequested(this, direction);
        }
    }

    public int getFloor() {
        return floor;
    }

    public boolean isLit(Direction direction) {
        return litButtons.contains(direction);
    }

    public int waitingCount(Direction direction) {
        Deque<Passenger> queue = waiting.get(direction);
        return queue == null ? 0 : queue.size();
    }

    public boolean hasWaiting(Direction direction) {
        return waitingCount(direction) > 0;
    }

    public boolean hasAnyWaiting() {
        return hasWaiting(Direction.UP) || hasWaiting(Direction.DOWN);
    }

    /** The direction with more people waiting, or {@link Direction#NONE} if nobody waits. */
    Direction busiestWaitingDirection() {
        int up = waitingCount(Direction.UP);
        int down = waitingCount(Direction.DOWN);
        if (up == 0 && down == 0) {
            return Direction.NONE;
        }
        return up >= down ? Direction.UP : Direction.DOWN;
    }

    /** Removes up to {@code max} people waiting to go {@code direction}, first come first served. */
    List<Passenger> takeWaiting(Direction direction, int max) {
        Deque<Passenger> queue = waiting.get(direction);
        List<Passenger> taken = new ArrayList<>();
        while (queue != null && !queue.isEmpty() && taken.size() < max) {
            taken.add(queue.pollFirst());
        }
        return taken;
    }

    void turnOffButton(Direction direction) {
        litButtons.remove(direction);
    }

    /** Fire alarm: everyone waiting gives up (takes the stairs) and both buttons go dark. */
    List<Passenger> cancelAll(int tick) {
        List<Passenger> cancelled = new ArrayList<>();
        for (Deque<Passenger> queue : waiting.values()) {
            for (Passenger passenger : queue) {
                passenger.cancel(tick);
                cancelled.add(passenger);
            }
            queue.clear();
        }
        litButtons.clear();
        return cancelled;
    }
}
