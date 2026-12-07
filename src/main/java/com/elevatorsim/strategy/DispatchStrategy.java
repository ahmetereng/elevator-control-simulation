package com.elevatorsim.strategy;

import com.elevatorsim.core.HallCall;
import com.elevatorsim.elevator.Elevator;

import java.util.List;
import java.util.Optional;

/**
 * <b>Strategy pattern – Strategy.</b>
 * A dispatching algorithm: given a new hall call and the cars that are able to take it,
 * decide which car goes. Implementations must not change the cars; they only read them.
 */
public interface DispatchStrategy {

    /** Short identifier used on the command line, e.g. {@code nearest}. */
    String name();

    /** One-line explanation shown by the {@code strategy} command. */
    String description();

    /**
     * @param call       the hall call to serve
     * @param candidates cars that are in service and not full (never empty)
     * @return the chosen car, which must be one of {@code candidates}
     */
    Optional<Elevator> selectElevator(HallCall call, List<Elevator> candidates);
}
