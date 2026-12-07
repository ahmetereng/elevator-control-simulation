package com.elevatorsim.observer;

import java.util.Map;

/**
 * Snapshot of the performance figures collected by {@link StatisticsCollector}.
 * All times are in ticks.
 *
 * @param boarded          passengers that got into a car
 * @param delivered        passengers that reached their destination
 * @param evacuated        passengers that left a car at the lobby because of a fire alarm
 * @param averageWait      mean time between pressing the hall button and boarding
 * @param maxWait          longest such time
 * @param averageRide      mean time spent inside a car
 * @param averageJourney   mean time from pressing the button to arriving
 * @param floorsTravelled  floors travelled by all cars together (energy use)
 * @param floorsByElevator floors travelled per car
 */
public record StatisticsReport(int boarded,
                               int delivered,
                               int evacuated,
                               double averageWait,
                               int maxWait,
                               double averageRide,
                               double averageJourney,
                               int floorsTravelled,
                               Map<String, Integer> floorsByElevator) {

    public StatisticsReport {
        floorsByElevator = Map.copyOf(floorsByElevator);
    }
}
