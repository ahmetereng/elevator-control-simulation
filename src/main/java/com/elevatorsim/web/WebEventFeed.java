package com.elevatorsim.web;

import com.elevatorsim.observer.ElevatorEvent;
import com.elevatorsim.observer.ElevatorObserver;
import com.elevatorsim.observer.EventType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * <b>Observer pattern – ConcreteObserver.</b>
 * Keeps the most recent elevator events so the browser can show a live event log.
 * The web interface was added without changing a single line of {@code Elevator}:
 * it simply subscribes one more observer, just like the floor displays do.
 */
public final class WebEventFeed implements ElevatorObserver {

    /** An event with a running number, so the page can tell which entries are new. */
    public record Entry(long sequence, ElevatorEvent event) {
    }

    private final int capacity;
    private final Deque<Entry> entries = new ArrayDeque<>();
    private long nextSequence = 1;

    public WebEventFeed(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.capacity = capacity;
    }

    @Override
    public synchronized void onElevatorEvent(ElevatorEvent event) {
        if (event.type() == EventType.SNAPSHOT) {
            return;   // only real changes belong in the log
        }
        entries.addLast(new Entry(nextSequence++, event));
        while (entries.size() > capacity) {
            entries.removeFirst();
        }
    }

    /** Up to {@code max} most recent entries, oldest first. */
    public synchronized List<Entry> latest(int max) {
        List<Entry> all = new ArrayList<>(entries);
        return List.copyOf(all.subList(Math.max(0, all.size() - max), all.size()));
    }

    public synchronized int size() {
        return entries.size();
    }
}
