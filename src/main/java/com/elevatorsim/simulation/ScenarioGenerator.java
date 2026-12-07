package com.elevatorsim.simulation;

import com.elevatorsim.core.BuildingConfig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Creates reproducible random passenger scenarios. The same pattern, count, building and seed
 * always produce exactly the same requests, which makes strategy comparisons fair.
 */
public final class ScenarioGenerator {

    /** Share of passengers that follow the rush-hour pattern; the rest travel randomly. */
    private static final double RUSH_SHARE = 0.8;

    private ScenarioGenerator() {
    }

    /**
     * @param pattern traffic pattern
     * @param count   number of passengers
     * @param floors  number of floors in the building
     * @param seed    random seed
     * @return requests sorted by tick; arrivals are spread over {@code count} ticks
     */
    public static List<ScheduledRequest> generate(TrafficPattern pattern, int count, int floors, long seed) {
        if (count < 1) {
            throw new IllegalArgumentException("count must be at least 1");
        }
        if (floors < 2) {
            throw new IllegalArgumentException("floors must be at least 2");
        }
        Random random = new Random(seed);
        int lobby = BuildingConfig.LOBBY;
        List<ScheduledRequest> requests = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int tick = 1 + random.nextInt(count);
            boolean rush = random.nextDouble() < RUSH_SHARE;
            int origin;
            int destination;
            if (pattern == TrafficPattern.MORNING && rush) {
                origin = lobby;
                destination = 1 + random.nextInt(floors - 1);
            } else if (pattern == TrafficPattern.EVENING && rush) {
                origin = 1 + random.nextInt(floors - 1);
                destination = lobby;
            } else {
                origin = random.nextInt(floors);
                destination = random.nextInt(floors - 1);
                if (destination >= origin) {
                    destination++;   // any floor except the origin, without a retry loop
                }
            }
            requests.add(new ScheduledRequest(tick, origin, destination));
        }
        requests.sort(Comparator.comparingInt(ScheduledRequest::tick));
        return List.copyOf(requests);
    }
}
