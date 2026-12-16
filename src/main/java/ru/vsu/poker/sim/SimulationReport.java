package ru.vsu.poker.sim;

import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Статистика симуляции: что было за раздачи и как сыграла каждая стратегия.
 *
 * @param hands             сколько раздач сыграно
 * @param averagePot        средний размер банка
 * @param minPot            наименьший банк
 * @param maxPot            наибольший банк
 * @param showdowns         в скольких раздачах были вскрыты карты
 * @param showdownFrequency доля раздач со вскрытием (от 0 до 1)
 * @param strategies        итоги по стратегиям в порядке, в котором они заданы
 */
public record SimulationReport(int hands, double averagePot, int minPot, int maxPot, long showdowns,
                               double showdownFrequency, List<StrategyStats> strategies) {

    /**
     * Итоги одной стратегии. Каждая стратегия играет в каждой раздаче ровно одним местом.
     *
     * @param name         название стратегии
     * @param potsWon      сколько раз выиграла основной банк (при ничьей выигрывают все, кто делил банк)
     * @param potsWonShare доля выигранных банков: выигранные делятся на все раздачи
     * @param averageNet   средняя прибыль за раздачу в фишках
     */
    public record StrategyStats(String name, long potsWon, double potsWonShare, double averageNet) {
    }

    public SimulationReport {
        strategies = List.copyOf(strategies);
    }

    /**
     * Считает статистику по итогам раздач. Вся работа сделана потоками и коллекторами.
     *
     * @param strategyNames названия стратегий в нужном порядке
     * @param outcomes      итоги раздач
     * @return отчёт
     * @throws IllegalArgumentException если раздач нет
     */
    public static SimulationReport of(List<String> strategyNames, List<HandOutcome> outcomes) {
        if (outcomes.isEmpty()) {
            throw new IllegalArgumentException("Нет ни одной раздачи");
        }
        int hands = outcomes.size();
        IntSummaryStatistics pots = outcomes.stream().mapToInt(HandOutcome::pot).summaryStatistics();
        Map<Boolean, Long> byShowdown = outcomes.stream()
                .collect(Collectors.partitioningBy(HandOutcome::showdown, Collectors.counting()));
        Map<String, Long> won = outcomes.stream()
                .flatMap(o -> o.results().stream())
                .filter(HandOutcome.PlayerResult::wonPot)
                .collect(Collectors.groupingBy(HandOutcome.PlayerResult::strategy, Collectors.counting()));
        Map<String, Double> net = outcomes.stream()
                .flatMap(o -> o.results().stream())
                .collect(Collectors.groupingBy(HandOutcome.PlayerResult::strategy,
                        Collectors.averagingInt(HandOutcome.PlayerResult::net)));

        List<StrategyStats> stats = strategyNames.stream()
                .map(name -> new StrategyStats(name, won.getOrDefault(name, 0L),
                        won.getOrDefault(name, 0L) / (double) hands, net.getOrDefault(name, 0.0)))
                .toList();
        long showdowns = byShowdown.get(true);
        return new SimulationReport(hands, pots.getAverage(), pots.getMin(), pots.getMax(), showdowns,
                showdowns / (double) hands, stats);
    }
}
