package com.elevatorsim.observer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * <b>Observer pattern – ConcreteObserver.</b>
 * Measures waiting time, riding time and distance travelled purely by listening to elevator
 * events. Because measurement is an observer, it can be attached to any simulation (the
 * interactive one or the strategy comparison runs) without touching elevator code.
 */
public final class StatisticsCollector implements ElevatorObserver {

    private final List<Integer> waitTimes = new ArrayList<>();
    private final List<Integer> rideTimes = new ArrayList<>();
    private final List<Integer> journeyTimes = new ArrayList<>();
    private final Map<String, Integer> floorsByElevator = new TreeMap<>();
    private int evacuated;

    @Override
    public void onElevatorEvent(ElevatorEvent event) {
        switch (event.type()) {
            case SNAPSHOT -> floorsByElevator.putIfAbsent(event.elevatorId(), 0);
            case MOVED -> floorsByElevator.merge(event.elevatorId(), 1, Integer::sum);
            case PASSENGER_BOARDED -> waitTimes.add(event.passenger().waitTime());
            case PASSENGER_ALIGHTED -> {
                rideTimes.add(event.passenger().rideTime());
                journeyTimes.add(event.passenger().journeyTime());
            }
            case PASSENGER_EVACUATED -> evacuated++;
            default -> {
                // other events do not affect the statistics
            }
        }
    }

    public StatisticsReport report() {
        int floors = floorsByElevator.values().stream().mapToInt(Integer::intValue).sum();
        return new StatisticsReport(
                waitTimes.size(),
                rideTimes.size(),
                evacuated,
                average(waitTimes),
                waitTimes.isEmpty() ? 0 : Collections.max(waitTimes),
                average(rideTimes),
                average(journeyTimes),
                floors,
                floorsByElevator);
    }

    private static double average(List<Integer> values) {
        return values.stream().mapToInt(Integer::intValue).average().orElse(0);
    }
}
