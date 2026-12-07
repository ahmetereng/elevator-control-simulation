package com.elevatorsim.elevator;

import com.elevatorsim.core.Direction;
import com.elevatorsim.core.HallCall;
import com.elevatorsim.core.Passenger;
import com.elevatorsim.core.SimulationClock;
import com.elevatorsim.mediator.ElevatorMediator;
import com.elevatorsim.observer.ElevatorEvent;
import com.elevatorsim.observer.ElevatorEventSource;
import com.elevatorsim.observer.ElevatorObserver;
import com.elevatorsim.observer.EventType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * One elevator car. It plays a role in three patterns at the same time:
 * <ul>
 *   <li><b>State – Context:</b> what the car does on every tick, and how it reacts to a fire
 *       alarm, is delegated to its current {@link ElevatorState}.</li>
 *   <li><b>Observer – ConcreteSubject:</b> every change is pushed to the registered
 *       {@link ElevatorObserver}s as an {@link ElevatorEvent}.</li>
 *   <li><b>Mediator – Colleague:</b> the car never talks to other cars or to floor panels;
 *       it only talks to its {@link ElevatorMediator}.</li>
 * </ul>
 *
 * <p>The package-private methods form the small "toolbox" the state objects use. They live in
 * the same package as the states, so they are not visible to the rest of the system.
 */
public class Elevator implements ElevatorEventSource {

    private final String id;
    private final int minFloor;
    private final int maxFloor;
    private final int capacity;
    private final int doorOpenTicks;
    private final SimulationClock clock;

    private final List<ElevatorObserver> observers = new ArrayList<>();
    private final List<Passenger> passengers = new ArrayList<>();
    /** Floors chosen by the passengers riding in the car. */
    private final TreeSet<Integer> cabinStops = new TreeSet<>();
    /** Hall calls the mediator asked this car to serve. */
    private final Set<HallCall> hallCalls = new LinkedHashSet<>();

    private ElevatorMediator mediator;
    private ElevatorState state = new IdleState();
    private int currentFloor;
    private Direction direction = Direction.NONE;
    private int floorsTravelled;

    public Elevator(String id, int minFloor, int maxFloor, int capacity, int doorOpenTicks, SimulationClock clock) {
        if (minFloor >= maxFloor) {
            throw new IllegalArgumentException("minFloor must be lower than maxFloor");
        }
        if (capacity < 1 || doorOpenTicks < 1) {
            throw new IllegalArgumentException("capacity and doorOpenTicks must be positive");
        }
        this.id = Objects.requireNonNull(id, "id");
        this.minFloor = minFloor;
        this.maxFloor = maxFloor;
        this.capacity = capacity;
        this.doorOpenTicks = doorOpenTicks;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.currentFloor = minFloor;
    }

    public void setMediator(ElevatorMediator mediator) {
        this.mediator = Objects.requireNonNull(mediator, "mediator");
    }

    // ------------------------------------------------------------------------------------------
    // Commands from the simulation loop and the mediator
    // ------------------------------------------------------------------------------------------

    /** Advances the car by one tick. What actually happens depends entirely on the current state. */
    public void tick() {
        state.tick(this);
    }

    /** The mediator asks this car to pick up the people behind {@code call}. */
    public void assignHallCall(HallCall call) {
        requireValidFloor(call.floor());
        if (hallCalls.add(call)) {
            emit(EventType.HALL_CALL_ASSIGNED, null, "assigned hall call " + call);
        }
    }

    /** The mediator tells this car that somebody else already picked those people up. */
    public void cancelHallCall(HallCall call) {
        if (hallCalls.remove(call)) {
            emit(EventType.HALL_CALL_CANCELLED, null, "hall call " + call + " was served by another car");
        }
    }

    public void fireAlarm() {
        state.onFireAlarm(this);
    }

    public void fireAlarmCleared() {
        state.onAlarmCleared(this);
    }

    // ------------------------------------------------------------------------------------------
    // Queries (used by the mediator, the strategies and the console renderer)
    // ------------------------------------------------------------------------------------------

    /** Whether the mediator may send this car to new hall calls (false during fire recall). */
    public boolean isAvailableForDispatch() {
        return state.acceptsHallCalls();
    }

    /** Whether the car has nothing left to do in its current state. */
    public boolean isResting() {
        return state.isResting(this);
    }

    /** True if the car is standing at the call's floor with open doors, going the caller's way. */
    public boolean canBoardNow(HallCall call) {
        return state instanceof DoorsOpenState
                && currentFloor == call.floor()
                && !isFull()
                && (direction == call.direction() || direction == Direction.NONE);
    }

    public String getId() {
        return id;
    }

    public int getCurrentFloor() {
        return currentFloor;
    }

    public Direction getDirection() {
        return direction;
    }

    public String getStateName() {
        return state.name();
    }

    public int getMinFloor() {
        return minFloor;
    }

    public int getMaxFloor() {
        return maxFloor;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getDoorOpenTicks() {
        return doorOpenTicks;
    }

    public int getPassengerCount() {
        return passengers.size();
    }

    public int getFreeCapacity() {
        return capacity - passengers.size();
    }

    public boolean isFull() {
        return passengers.size() >= capacity;
    }

    public int getFloorsTravelled() {
        return floorsTravelled;
    }

    public List<Passenger> getPassengers() {
        return List.copyOf(passengers);
    }

    public SortedSet<Integer> getCabinStops() {
        return Collections.unmodifiableSortedSet(new TreeSet<>(cabinStops));
    }

    public Set<HallCall> getAssignedHallCalls() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(hallCalls));
    }

    /** Every floor the car still has to visit (cabin stops and assigned hall calls). */
    public SortedSet<Integer> getTargetFloors() {
        return Collections.unmodifiableSortedSet(targetFloors());
    }

    public int getPendingStopCount() {
        return targetFloors().size();
    }

    // ------------------------------------------------------------------------------------------
    // Observer pattern: subject side
    // ------------------------------------------------------------------------------------------

    @Override
    public void addObserver(ElevatorObserver observer) {
        observers.add(Objects.requireNonNull(observer, "observer"));
        observer.onElevatorEvent(event(EventType.SNAPSHOT, null, "observer attached"));
    }

    @Override
    public void removeObserver(ElevatorObserver observer) {
        observers.remove(observer);
    }

    private void emit(EventType type, Passenger passenger, String detail) {
        ElevatorEvent event = event(type, passenger, detail);
        for (ElevatorObserver observer : List.copyOf(observers)) {
            observer.onElevatorEvent(event);
        }
    }

    private ElevatorEvent event(EventType type, Passenger passenger, String detail) {
        return new ElevatorEvent(type, clock.now(), id, currentFloor, direction, state.name(),
                passengers.size(), passenger, detail);
    }

    // ------------------------------------------------------------------------------------------
    // Toolbox for the state objects (package-private)
    // ------------------------------------------------------------------------------------------

    void changeState(ElevatorState next) {
        String previous = state.name();
        state = Objects.requireNonNull(next, "next state");
        emit(EventType.STATE_CHANGED, null, previous + " -> " + next.name());
        next.onEnter(this);
    }

    void moveOneFloor(Direction travel) {
        if (travel == Direction.NONE) {
            throw new IllegalArgumentException("Cannot move without a direction");
        }
        int target = currentFloor + travel.step();
        requireValidFloor(target);
        currentFloor = target;
        direction = travel;
        floorsTravelled++;
        emit(EventType.MOVED, null, "moved " + travel.name().toLowerCase(Locale.ROOT) + " to floor " + target);
    }

    void updateDirection(Direction newDirection) {
        if (newDirection != direction) {
            Direction old = direction;
            direction = newDirection;
            emit(EventType.DIRECTION_CHANGED, null, "direction " + old + " -> " + newDirection);
        }
    }

    boolean hasTargets() {
        return !cabinStops.isEmpty() || !hallCalls.isEmpty();
    }

    /** Is there any floor to visit strictly beyond the current floor in {@code travel} direction? */
    boolean hasTargetsBeyond(Direction travel) {
        NavigableSet<Integer> targets = targetFloors();
        return switch (travel) {
            case UP -> targets.higher(currentFloor) != null;
            case DOWN -> targets.lower(currentFloor) != null;
            case NONE -> false;
        };
    }

    boolean hasTargetAtCurrentFloor() {
        return cabinStops.contains(currentFloor) || hasCallHere(Direction.UP) || hasCallHere(Direction.DOWN);
    }

    /** Decides, right after moving one floor, whether the car must stop here. */
    boolean shouldStopAtCurrentFloor() {
        if (cabinStops.contains(currentFloor) || hasCallHere(direction)) {
            return true;
        }
        // Turn-around point: somebody here wants the opposite way and nothing is further ahead.
        return hasCallHere(direction.opposite()) && !hasTargetsBeyond(direction);
    }

    /**
     * Chooses the next state when the car is free to move (doors just closed, plans changed, ...).
     * Uses the LOOK rule: keep going while there is work ahead, otherwise turn around,
     * otherwise rest.
     */
    ElevatorState nextStateFromHere() {
        Direction next = chooseTravelDirection();
        updateDirection(next);
        return switch (next) {
            case UP -> new MovingUpState();
            case DOWN -> new MovingDownState();
            case NONE -> new IdleState();
        };
    }

    /** Arrival at a floor: unload, decide which way to serve, then board the waiting people. */
    void openDoorsAndServe() {
        emit(EventType.DOORS_OPENED, null, "doors open at floor " + currentFloor);
        unloadArrivingPassengers();
        updateDirection(chooseServiceDirection());
        boardWaitingPassengers();
    }

    /** While the doors are open, did new people press the button for our direction? */
    boolean hasBoardableCallHere() {
        if (isFull()) {
            return false;
        }
        if (direction == Direction.NONE) {
            return hasCallHere(Direction.UP) || hasCallHere(Direction.DOWN);
        }
        return hasCallHere(direction);
    }

    void boardLateArrivals() {
        if (direction == Direction.NONE) {
            updateDirection(chooseServiceDirection());
        }
        boardWaitingPassengers();
    }

    void closeDoors() {
        emit(EventType.DOORS_CLOSED, null, "doors closed");
    }

    /** Fire recall: forget every destination and hall call. */
    void dropAllRequests() {
        hallCalls.clear();
        cabinStops.clear();
    }

    /** Fire recall: everybody leaves the car at the lobby. */
    void evacuatePassengers() {
        emit(EventType.DOORS_OPENED, null, "fire recall complete, doors held open at the lobby");
        for (Passenger passenger : List.copyOf(passengers)) {
            passengers.remove(passenger);
            passenger.evacuate(clock.now());
            emit(EventType.PASSENGER_EVACUATED, passenger, passenger + " evacuated at the lobby");
        }
    }

    /** After a fire alarm is cleared mid-trip, the riders still want to reach their floors. */
    void restoreCabinStops() {
        passengers.forEach(passenger -> cabinStops.add(passenger.getDestination()));
    }

    // ------------------------------------------------------------------------------------------
    // Internal helpers
    // ------------------------------------------------------------------------------------------

    private void unloadArrivingPassengers() {
        cabinStops.remove(currentFloor);
        Iterator<Passenger> iterator = passengers.iterator();
        while (iterator.hasNext()) {
            Passenger passenger = iterator.next();
            if (passenger.getDestination() == currentFloor) {
                iterator.remove();
                passenger.alight(clock.now());
                emit(EventType.PASSENGER_ALIGHTED, passenger, passenger + " got off (ride "
                        + ticks(passenger.rideTime()) + ", journey " + ticks(passenger.journeyTime()) + ")");
            }
        }
    }

    private void boardWaitingPassengers() {
        Direction serving = direction;
        List<Passenger> boarding = mediator.elevatorArrived(this, currentFloor, serving, getFreeCapacity());
        if (serving == Direction.NONE && !boarding.isEmpty()) {
            updateDirection(boarding.get(0).direction());
        }
        if (direction != Direction.NONE) {
            hallCalls.remove(new HallCall(currentFloor, direction));
        }
        for (Passenger passenger : boarding) {
            passenger.board(clock.now());
            passengers.add(passenger);
            cabinStops.add(passenger.getDestination());
            emit(EventType.PASSENGER_BOARDED, passenger,
                    passenger + " boarded (waited " + ticks(passenger.waitTime()) + ")");
        }
    }

    /** Which way will the car go after this stop? People going that way may board. */
    private Direction chooseServiceDirection() {
        if (direction != Direction.NONE) {
            if (hasTargetsBeyond(direction) || hasCallHere(direction)) {
                return direction;
            }
            Direction back = direction.opposite();
            if (hasCallHere(back) || hasTargetsBeyond(back)) {
                return back;
            }
            return Direction.NONE;
        }
        if (hasCallHere(Direction.UP)) {
            return Direction.UP;
        }
        if (hasCallHere(Direction.DOWN)) {
            return Direction.DOWN;
        }
        return chooseTravelDirection();
    }

    private Direction chooseTravelDirection() {
        if (direction != Direction.NONE) {
            if (hasTargetsBeyond(direction)) {
                return direction;
            }
            return hasTargetsBeyond(direction.opposite()) ? direction.opposite() : Direction.NONE;
        }
        NavigableSet<Integer> targets = targetFloors();
        Integer above = targets.higher(currentFloor);
        Integer below = targets.lower(currentFloor);
        if (above == null && below == null) {
            return Direction.NONE;
        }
        if (below == null) {
            return Direction.UP;
        }
        if (above == null) {
            return Direction.DOWN;
        }
        return above - currentFloor <= currentFloor - below ? Direction.UP : Direction.DOWN;
    }

    private boolean hasCallHere(Direction callDirection) {
        return callDirection != Direction.NONE && hallCalls.contains(new HallCall(currentFloor, callDirection));
    }

    private NavigableSet<Integer> targetFloors() {
        TreeSet<Integer> targets = new TreeSet<>(cabinStops);
        hallCalls.forEach(call -> targets.add(call.floor()));
        return targets;
    }

    private static String ticks(int count) {
        return count == 1 ? "1 tick" : count + " ticks";
    }

    private void requireValidFloor(int floor) {
        if (floor < minFloor || floor > maxFloor) {
            throw new IllegalArgumentException("Floor " + floor + " is outside " + minFloor + ".." + maxFloor);
        }
    }

    @Override
    public String toString() {
        return "Elevator " + id + " @" + currentFloor + " " + direction.symbol() + " " + state.name();
    }
}
