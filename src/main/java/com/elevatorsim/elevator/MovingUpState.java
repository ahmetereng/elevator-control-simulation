package com.elevatorsim.elevator;

import com.elevatorsim.core.Direction;

/** <b>State pattern – ConcreteState.</b> The car is travelling upwards. */
final class MovingUpState extends MovingState {

    MovingUpState() {
        super(Direction.UP);
    }

    @Override
    public String name() {
        return "MOVING_UP";
    }
}
