package com.elevatorsim.core;

import java.util.Objects;

/**
 * A request made by pressing the up or down button on a floor (a "hall call").
 * Pressing the same button twice on the same floor produces the same (equal) hall call.
 */
public record HallCall(int floor, Direction direction) {

    public HallCall {
        Objects.requireNonNull(direction, "direction");
        if (direction == Direction.NONE) {
            throw new IllegalArgumentException("A hall call must be UP or DOWN");
        }
    }

    @Override
    public String toString() {
        return floor + direction.symbol();
    }
}
