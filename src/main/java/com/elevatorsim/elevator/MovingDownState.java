package com.elevatorsim.elevator;

import com.elevatorsim.core.Direction;

/** <b>State pattern – ConcreteState.</b> The car is travelling downwards. */
final class MovingDownState extends MovingState {

    MovingDownState() {
        super(Direction.DOWN);
    }

    @Override
    public String name() {
        return "MOVING_DOWN";
    }
}
