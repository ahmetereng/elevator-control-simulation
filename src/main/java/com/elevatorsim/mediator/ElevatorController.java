package com.elevatorsim.mediator;

import com.elevatorsim.core.Direction;
import com.elevatorsim.core.HallCall;
import com.elevatorsim.core.Passenger;
import com.elevatorsim.core.SimulationClock;
import com.elevatorsim.elevator.Elevator;
import com.elevatorsim.strategy.DispatchStrategy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * <b>Mediator pattern – ConcreteMediator</b> and <b>Strategy pattern – Context</b>.
 *
 * <p>The building's group controller. It owns all coordination logic between the cars and the
 * floor panels:
 * <ul>
 *   <li>turns a pressed hall button into an assignment for exactly one car,</li>
 *   <li>hands waiting passengers to a car that opened its doors,</li>
 *   <li>cancels the trip of a car whose callers were already picked up by another car,</li>
 *   <li>re-dispatches a call when a full car had to leave people behind,</li>
 *   <li>coordinates the fire recall of every car.</li>
 * </ul>
 * The only decision it does <em>not</em> make itself is "which car should take this call?";
 * that is delegated to the interchangeable {@link DispatchStrategy}.
 */
public class ElevatorController implements ElevatorMediator {

    private final SimulationClock clock;
    private final List<Elevator> elevators = new ArrayList<>();
    private final Map<Integer, FloorPanel> panels = new TreeMap<>();
    private final Map<HallCall, Elevator> assignments = new HashMap<>();
    /** Calls no car could take yet (all cars full or out of service). Retried every tick. */
    private final Set<HallCall> pendingCalls = new LinkedHashSet<>();

    private DispatchStrategy strategy;
    private boolean fireAlarmActive;

    public ElevatorController(SimulationClock clock, DispatchStrategy strategy) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.strategy = Objects.requireNonNull(strategy, "strategy");
    }

    public void registerElevator(Elevator elevator) {
        elevators.add(Objects.requireNonNull(elevator, "elevator"));
        elevator.setMediator(this);
    }

    public void registerFloorPanel(FloorPanel panel) {
        panels.put(panel.getFloor(), panel);
    }

    // ------------------------------------------------------------------------------------------
    // Mediator protocol (called by the colleagues)
    // ------------------------------------------------------------------------------------------

    @Override
    public void hallCallRequested(FloorPanel panel, Direction direction) {
        if (fireAlarmActive) {
            throw new IllegalStateException("Fire alarm is active: hall calls are disabled");
        }
        dispatch(new HallCall(panel.getFloor(), direction));
    }

    @Override
    public List<Passenger> elevatorArrived(Elevator elevator, int floor, Direction direction, int freeCapacity) {
        FloorPanel panel = panel(floor);
        Direction serving = direction != Direction.NONE ? direction : panel.busiestWaitingDirection();
        if (serving == Direction.NONE) {
            return List.of();
        }

        List<Passenger> boarding = panel.takeWaiting(serving, freeCapacity);
        HallCall call = new HallCall(floor, serving);
        Elevator owner = assignments.remove(call);

        if (panel.hasWaiting(serving)) {
            // The car is full and people are left behind: the call stays open.
            if (owner != null && owner != elevator) {
                assignments.put(call, owner);   // another car is already on its way
            } else {
                pendingCalls.add(call);         // find another car on the next tick
            }
        } else {
            panel.turnOffButton(serving);
            if (owner != null && owner != elevator) {
                owner.cancelHallCall(call);     // that car no longer needs to come
            }
        }
        return boarding;
    }

    // ------------------------------------------------------------------------------------------
    // Operations used by the simulation
    // ------------------------------------------------------------------------------------------

    /** One tick of the whole group: retry waiting calls, then let every car act. */
    public void tick() {
        dispatchPendingCalls();
        for (Elevator elevator : elevators) {
            elevator.tick();
        }
    }

    /** Strategy pattern: swap the dispatching algorithm at runtime. */
    public void setStrategy(DispatchStrategy strategy) {
        this.strategy = Objects.requireNonNull(strategy, "strategy");
    }

    public DispatchStrategy getStrategy() {
        return strategy;
    }

    /**
     * Starts the fire recall: every hall call is cancelled, the people waiting on the floors are
     * sent to the stairs and every car is told to go to the lobby.
     *
     * @return the number of waiting passengers whose requests were cancelled
     */
    public int activateFireAlarm() {
        if (fireAlarmActive) {
            return 0;
        }
        fireAlarmActive = true;
        pendingCalls.clear();
        assignments.clear();
        int cancelled = 0;
        for (FloorPanel panel : panels.values()) {
            cancelled += panel.cancelAll(clock.now()).size();
        }
        elevators.forEach(Elevator::fireAlarm);
        return cancelled;
    }

    public void clearFireAlarm() {
        if (!fireAlarmActive) {
            return;
        }
        fireAlarmActive = false;
        elevators.forEach(Elevator::fireAlarmCleared);
    }

    public boolean isFireAlarmActive() {
        return fireAlarmActive;
    }

    /** True when nobody is waiting, no call is pending and every car is resting. */
    public boolean isQuiescent() {
        return pendingCalls.isEmpty()
                && panels.values().stream().noneMatch(FloorPanel::hasAnyWaiting)
                && elevators.stream().allMatch(Elevator::isResting);
    }

    public Optional<Elevator> assignedElevator(HallCall call) {
        return Optional.ofNullable(assignments.get(call));
    }

    public Set<HallCall> getPendingCalls() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(pendingCalls));
    }

    public List<Elevator> getElevators() {
        return List.copyOf(elevators);
    }

    // ------------------------------------------------------------------------------------------
    // Internal coordination
    // ------------------------------------------------------------------------------------------

    private void dispatch(HallCall call) {
        if (assignments.containsKey(call)) {
            return;
        }
        // A car is standing right here with open doors going our way: just hold the doors.
        for (Elevator elevator : elevators) {
            if (elevator.canBoardNow(call)) {
                assign(call, elevator);
                return;
            }
        }
        List<Elevator> candidates = elevators.stream()
                .filter(Elevator::isAvailableForDispatch)
                .filter(elevator -> !elevator.isFull())
                .toList();
        Optional<Elevator> chosen = candidates.isEmpty()
                ? Optional.empty()
                : strategy.selectElevator(call, candidates);
        if (chosen.isPresent()) {
            if (!candidates.contains(chosen.get())) {
                throw new IllegalStateException(strategy.name() + " chose a car that was not a candidate");
            }
            assign(call, chosen.get());
        } else {
            pendingCalls.add(call);
        }
    }

    private void dispatchPendingCalls() {
        if (pendingCalls.isEmpty()) {
            return;
        }
        List<HallCall> retry = new ArrayList<>(pendingCalls);
        pendingCalls.clear();
        for (HallCall call : retry) {
            if (panel(call.floor()).hasWaiting(call.direction())) {
                dispatch(call);
            }
        }
    }

    private void assign(HallCall call, Elevator elevator) {
        assignments.put(call, elevator);
        elevator.assignHallCall(call);
    }

    private FloorPanel panel(int floor) {
        FloorPanel panel = panels.get(floor);
        if (panel == null) {
            throw new IllegalArgumentException("No floor panel registered for floor " + floor);
        }
        return panel;
    }
}
