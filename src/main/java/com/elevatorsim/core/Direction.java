package com.elevatorsim.core;

/** Travel direction of an elevator car or of a hall call. */
public enum Direction {
    UP("^", 1),
    DOWN("v", -1),
    NONE("-", 0);

    private final String symbol;
    private final int step;

    Direction(String symbol, int step) {
        this.symbol = symbol;
        this.step = step;
    }

    /** One-character arrow used by the console output: {@code ^}, {@code v} or {@code -}. */
    public String symbol() {
        return symbol;
    }

    /** Floor delta of a single movement in this direction (+1, -1 or 0). */
    public int step() {
        return step;
    }

    public Direction opposite() {
        return switch (this) {
            case UP -> DOWN;
            case DOWN -> UP;
            case NONE -> NONE;
        };
    }

    /** Direction needed to travel from floor {@code from} to floor {@code to}. */
    public static Direction between(int from, int to) {
        if (to > from) {
            return UP;
        }
        return to < from ? DOWN : NONE;
    }
}
