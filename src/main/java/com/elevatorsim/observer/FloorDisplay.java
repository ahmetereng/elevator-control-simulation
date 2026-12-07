package com.elevatorsim.observer;

import java.util.Map;
import java.util.TreeMap;

/**
 * <b>Observer pattern – ConcreteObserver.</b>
 * The position indicator mounted on one floor. It shows where every car is and which way it is
 * going, highlights a car that has opened its doors on this floor, and shows {@code FIRE} for
 * cars in fire recall. It is updated only through events; it never polls the cars.
 */
public final class FloorDisplay implements ElevatorObserver {

    private final int floor;
    private final Map<String, String> indicators = new TreeMap<>();

    public FloorDisplay(int floor) {
        this.floor = floor;
    }

    @Override
    public void onElevatorEvent(ElevatorEvent event) {
        // Every event carries a full snapshot of the car, so any event refreshes the indicator.
        indicators.put(event.elevatorId(), formatIndicator(event));
    }

    private String formatIndicator(ElevatorEvent event) {
        if ("EMERGENCY".equals(event.stateName())) {
            return "FIRE";
        }
        if (event.floor() == floor && "DOORS_OPEN".equals(event.stateName())) {
            return "HERE" + event.direction().symbol();
        }
        return event.floor() + event.direction().symbol();
    }

    public int getFloor() {
        return floor;
    }

    /** What the indicator currently shows for one car, e.g. {@code "4^"}, {@code "HERE-"}, {@code "FIRE"}. */
    public String indicatorFor(String elevatorId) {
        return indicators.getOrDefault(elevatorId, "?");
    }
}
