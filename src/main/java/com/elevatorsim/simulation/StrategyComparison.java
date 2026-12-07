package com.elevatorsim.simulation;

import com.elevatorsim.core.BuildingConfig;
import com.elevatorsim.observer.StatisticsReport;
import com.elevatorsim.strategy.DispatchStrategy;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs exactly the same passenger scenarios once per dispatching strategy, each in a fresh
 * building, and averages the statistics. This is where swapping strategies pays off: the
 * comparison code does not know any concrete strategy.
 */
public final class StrategyComparison {

    /**
     * Figures of one strategy, averaged over all scenarios (all times in ticks).
     *
     * @param strategy        name of the strategy
     * @param runs            number of scenarios that were run
     * @param delivered       passengers delivered over all runs
     * @param averageWait     mean waiting time
     * @param maxWait         mean of the longest waiting time of each run
     * @param averageRide     mean time inside a car
     * @param averageJourney  mean time from pressing the button to arriving
     * @param floorsTravelled mean floors travelled by all cars together per run
     * @param ticks           mean ticks until the building was idle again
     * @param finished        false if any run hit the tick limit
     */
    public record Result(String strategy, int runs, int delivered, double averageWait, double maxWait,
                         double averageRide, double averageJourney, double floorsTravelled, double ticks,
                         boolean finished) {
    }

    private StrategyComparison() {
    }

    public static List<Result> run(BuildingConfig config,
                                   List<List<ScheduledRequest>> scenarios,
                                   List<DispatchStrategy> strategies,
                                   int maxTicks) {
        if (scenarios.isEmpty()) {
            throw new IllegalArgumentException("At least one scenario is needed");
        }
        List<Result> results = new ArrayList<>();
        for (DispatchStrategy strategy : strategies) {
            results.add(runStrategy(config, scenarios, strategy, maxTicks));
        }
        return List.copyOf(results);
    }

    private static Result runStrategy(BuildingConfig config, List<List<ScheduledRequest>> scenarios,
                                      DispatchStrategy strategy, int maxTicks) {
        int delivered = 0;
        double wait = 0;
        double maxWait = 0;
        double ride = 0;
        double journey = 0;
        double floors = 0;
        double ticks = 0;
        boolean finished = true;
        for (List<ScheduledRequest> scenario : scenarios) {
            Simulation simulation = new Simulation(config, strategy);
            simulation.schedule(scenario);
            ticks += simulation.runUntilIdle(maxTicks);
            finished &= simulation.isIdle();
            StatisticsReport report = simulation.getStatistics().report();
            delivered += report.delivered();
            wait += report.averageWait();
            maxWait += report.maxWait();
            ride += report.averageRide();
            journey += report.averageJourney();
            floors += report.floorsTravelled();
        }
        int runs = scenarios.size();
        return new Result(strategy.name(), runs, delivered, wait / runs, maxWait / runs, ride / runs,
                journey / runs, floors / runs, ticks / runs, finished);
    }
}
