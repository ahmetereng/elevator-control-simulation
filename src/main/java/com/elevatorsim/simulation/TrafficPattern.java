package com.elevatorsim.simulation;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** Typical traffic situations in an office building, used to generate random scenarios. */
public enum TrafficPattern {

    MIXED("mixed", "random trips between any two floors"),
    MORNING("morning", "morning rush: most people travel up from the lobby"),
    EVENING("evening", "evening rush: most people travel down to the lobby");

    private final String key;
    private final String description;

    TrafficPattern(String key, String description) {
        this.key = key;
        this.description = description;
    }

    public String key() {
        return key;
    }

    public String description() {
        return description;
    }

    public static Optional<TrafficPattern> byKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(pattern -> pattern.key.equals(normalized)).findFirst();
    }
}
