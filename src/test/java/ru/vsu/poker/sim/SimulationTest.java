package ru.vsu.poker.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.bot.CallingStationBot;
import ru.vsu.poker.bot.RandomBot;
import ru.vsu.poker.bot.ThresholdBot;
import ru.vsu.poker.game.Blinds;

/** Симуляция: воспроизводимость, независимость раздач и разумность статистики. */
class SimulationTest {
    private static final Blinds BLINDS = new Blinds(10, 20);

    private static List<Strategy> lineup() {
        return List.of(
                new Strategy("tight", r -> ThresholdBot.tight()),
                new Strategy("loose", r -> ThresholdBot.loose()),
                new Strategy("aggressive", r -> ThresholdBot.aggressive()),
                new Strategy("random", RandomBot::new),
                new Strategy("station", r -> new CallingStationBot()));
    }

    private static Simulation simulation(long seed) {
        return new Simulation(lineup(), BLINDS, 1000, seed);
    }

    @Test
    void sameSeedGivesTheSameReport() {
        assertEquals(simulation(5).run(200), simulation(5).run(200));
    }

    @Test
    void differentSeedGivesDifferentReport() {
        assertNotEquals(simulation(5).run(200), simulation(6).run(200));
    }

    @Test
    void handDoesNotDependOnOtherHands() {
        Simulation s = simulation(11);
        HandOutcome alone = s.playHand(37);
        s.run(100);
        assertEquals(alone, s.playHand(37));
    }

    @Test
    void handSeedsAreDistinct() {
        Simulation s = simulation(1);
        long distinct = IntStream.range(0, 1000).mapToLong(s::handSeed).distinct().count();
        assertEquals(1000, distinct);
    }

    @Test
    void chipsAreConservedInEveryHand() {
        Simulation s = simulation(3);
        for (int i = 0; i < 200; i++) {
            int total = s.playHand(i).results().stream().mapToInt(HandOutcome.PlayerResult::net).sum();
            assertEquals(0, total, "раздача " + i);
        }
    }

    @Test
    void everyStrategyPlaysEverySeatEquallyOften() {
        Simulation s = simulation(3);
        // за пять подряд идущих раздач каждая стратегия садится на каждое место по разу
        List<String> atSeat0 = IntStream.range(0, 5)
                .mapToObj(i -> s.playHand(i).results().get(0).strategy()).sorted().toList();
        assertEquals(List.of("aggressive", "loose", "random", "station", "tight"), atSeat0);
    }

    @Test
    void reportIsConsistent() {
        SimulationReport r = simulation(2).run(1000);

        assertEquals(1000, r.hands());
        assertTrue(r.minPot() >= 20 && r.minPot() <= r.averagePot() && r.averagePot() <= r.maxPot());
        assertTrue(r.showdownFrequency() >= 0 && r.showdownFrequency() <= 1);
        assertEquals(r.showdowns() / 1000.0, r.showdownFrequency(), 1e-12);
        assertEquals(List.of("tight", "loose", "aggressive", "random", "station"),
                r.strategies().stream().map(SimulationReport.StrategyStats::name).toList());
        for (SimulationReport.StrategyStats s : r.strategies()) {
            assertTrue(s.potsWonShare() >= 0 && s.potsWonShare() <= 1);
            assertEquals(s.potsWon() / 1000.0, s.potsWonShare(), 1e-12);
        }
        // в каждой раздаче банк выигрывает хотя бы один игрок
        assertTrue(r.strategies().stream().mapToLong(SimulationReport.StrategyStats::potsWon).sum() >= 1000);
        // игра с нулевой суммой: средние прибыли в сумме дают ноль
        assertEquals(0.0, r.strategies().stream().mapToDouble(SimulationReport.StrategyStats::averageNet).sum(), 1e-6);
    }

    @Test
    void reportEqualsManualRecomputation() {
        Simulation s = simulation(9);
        List<HandOutcome> outcomes = IntStream.range(0, 300).mapToObj(s::playHand).toList();
        double manualPot = 0;
        long manualShowdowns = 0;
        long station = 0;
        for (HandOutcome o : outcomes) {
            manualPot += o.pot();
            if (o.showdown()) {
                manualShowdowns++;
            }
            for (HandOutcome.PlayerResult p : o.results()) {
                if (p.strategy().equals("station") && p.wonPot()) {
                    station++;
                }
            }
        }
        SimulationReport r = s.run(300);

        assertEquals(manualPot / 300, r.averagePot(), 1e-9);
        assertEquals(manualShowdowns, r.showdowns());
        assertEquals(station, r.strategies().get(4).potsWon());
    }

    @Test
    void twoPlayersAndTenPlayersWork() {
        List<Strategy> two = lineup().subList(0, 2);
        assertEquals(50, new Simulation(two, BLINDS, 500, 1).run(50).hands());
        List<Strategy> ten = IntStream.range(0, 10)
                .mapToObj(i -> new Strategy("s" + i, r -> new CallingStationBot())).toList();
        assertEquals(20, new Simulation(ten, BLINDS, 500, 1).run(20).hands());
    }

    @Test
    void invalidSetupIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Simulation(lineup().subList(0, 1), BLINDS, 1000, 1));
        assertThrows(IllegalArgumentException.class, () -> new Simulation(
                List.of(lineup().get(0), lineup().get(0)), BLINDS, 1000, 1));
        assertThrows(IllegalArgumentException.class, () -> new Simulation(lineup(), BLINDS, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> simulation(1).run(0));
        assertThrows(IllegalArgumentException.class, () -> new Strategy(" ", r -> new CallingStationBot()));
    }

    @Test
    void parallelRunGivesExactlyTheSameReportAsSequential() {
        for (long seed : new long[]{1, 2, 3, 42, 2024}) {
            Simulation s = simulation(seed);
            assertEquals(s.run(300), s.runParallel(300), "зерно " + seed);
        }
    }

    @Test
    void parallelRunIsRepeatable() {
        assertEquals(simulation(8).runParallel(500), simulation(8).runParallel(500));
    }

    @Test
    void handsPlayedFromManyThreadsEqualHandsPlayedAlone() throws Exception {
        Simulation s = simulation(21);
        List<HandOutcome> alone = IntStream.range(0, 200).mapToObj(s::playHand).toList();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            List<java.util.concurrent.Future<HandOutcome>> futures = new java.util.ArrayList<>();
            for (int i = 199; i >= 0; i--) { // в обратном порядке, чтобы потоки пересекались как попало
                int index = i;
                futures.add(pool.submit(() -> s.playHand(index)));
            }
            for (int i = 0; i < 200; i++) {
                assertEquals(alone.get(i), futures.get(199 - i).get(), "раздача " + i);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void parallelRunRejectsZeroHands() {
        assertThrows(IllegalArgumentException.class, () -> simulation(1).runParallel(0));
    }
}
