package com.elevatorsim.mediator;

import com.elevatorsim.core.Direction;
import com.elevatorsim.core.Passenger;
import com.elevatorsim.elevator.Elevator;

import java.util.List;

/**
 * <b>Mediator pattern – Mediator.</b>
 * The only channel through which the colleagues ({@link Elevator} cars and {@link FloorPanel}s)
 * communicate. Cars never know about other cars or about floor panels, and panels never know
 * which car will come.
 */
public interface ElevatorMediator {

    /**
     * Called by a floor panel when a hall button lights up.
     *
     * @param panel     the floor panel whose button was pressed
     * @param direction the button that was pressed
     */
    void hallCallRequested(FloorPanel panel, Direction direction);

    /**
     * Called by a car that has opened its doors at a floor. The mediator hands over the waiting
     * passengers that can board and coordinates the other cars (for example cancels the trip of
     * another car that was sent for the same people).
     *
     * @param elevator     the car whose doors are open
     * @param floor        the floor it stopped at
     * @param direction    the direction the car will serve next; {@link Direction#NONE} means
     *                     "free, take whoever is waiting"
     * @param freeCapacity how many more passengers fit into the car
     * @return passengers boarding the car (never more than {@code freeCapacity})
     */
    List<Passenger> elevatorArrived(Elevator elevator, int floor, Direction direction, int freeCapacity);
}
