package com.elevatorsim.strategy;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Catalogue of the available dispatching algorithms, looked up by the name the web page sends. */
public final class DispatchStrategies {

    private DispatchStrategies() {
    }

    /** A fresh instance of every strategy, in display order. */
    public static List<DispatchStrategy> all() {
        return List.of(new NearestElevatorStrategy(), new LeastBusyStrategy(), new DirectionAwareStrategy());
    }

    public static Optional<DispatchStrategy> byName(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        return all().stream().filter(strategy -> strategy.name().equals(key)).findFirst();
    }

    public static List<String> names() {
        return all().stream().map(DispatchStrategy::name).toList();
    }
}
