package com.elevatorsim.web;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.observer.EventType;
import com.elevatorsim.simulation.Simulation;
import com.elevatorsim.strategy.NearestElevatorStrategy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Web: the event feed is one more observer")
class WebEventFeedTest {

    @Test
    void recordsRealChangesButNotTheAttachSnapshot() {
        Simulation simulation = new Simulation(new BuildingConfig(10, 1, 8, 2), new NearestElevatorStrategy());
        WebEventFeed feed = new WebEventFeed(100);

        simulation.addObserver(feed);
        assertEquals(0, feed.size(), "the snapshot sent on attach is not a change");

        simulation.requestRide(0, 3);
        simulation.runUntilIdle(50);

        List<WebEventFeed.Entry> entries = feed.latest(100);
        assertTrue(entries.stream().anyMatch(entry -> entry.event().type() == EventType.PASSENGER_ALIGHTED));
        assertTrue(entries.stream().noneMatch(entry -> entry.event().type() == EventType.SNAPSHOT));
    }

    @Test
    void keepsOnlyTheNewestEntriesInOrder() {
        Simulation simulation = new Simulation(new BuildingConfig(10, 1, 8, 2), new NearestElevatorStrategy());
        WebEventFeed feed = new WebEventFeed(5);
        simulation.addObserver(feed);

        simulation.requestRide(0, 9);
        simulation.runUntilIdle(50);

        assertEquals(5, feed.size());
        List<WebEventFeed.Entry> latest = feed.latest(3);
        assertEquals(3, latest.size());
        assertTrue(latest.get(0).sequence() < latest.get(1).sequence());
        assertTrue(latest.get(1).sequence() < latest.get(2).sequence());
        assertEquals(feed.latest(5).get(4), latest.get(2), "the last entry is the newest one");
    }
}
