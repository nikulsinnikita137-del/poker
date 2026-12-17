package ru.vsu.poker.sim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.stream.IntStream;
import ru.vsu.poker.bot.Bot;
import ru.vsu.poker.event.GameEvent;
import ru.vsu.poker.game.Blinds;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.Position;
import ru.vsu.poker.game.Table;

/**
 * Симуляция: много независимых раздач и статистика по ним. Сравнивает стратегии между собой.
 *
 * <p>Каждая раздача начинается с одинаковых стеков и играется со своим генератором, зерно которого
 * получается из базового зерна и номера раздачи. Поэтому результат раздачи зависит только от её номера:
 * симуляцию можно повторить, а раздачи можно считать в любом порядке (в том числе параллельно).
 *
 * <p>В каждой раздаче каждая стратегия занимает одно место, а между раздачами места сдвигаются по кругу.
 * Так ни одна стратегия не получает преимущества от места за столом (кнопка в первой раздаче всегда у места 0).
 */
public final class Simulation {
    private final List<Strategy> strategies;
    private final Blinds blinds;
    private final int startingStack;
    private final long baseSeed;

    /**
     * Создаёт объект.
     *
     * @param strategies    стратегии: по одной на место, от 2 до 10, названия различны
     * @param blinds        размеры блайндов
     * @param startingStack стек каждого игрока в начале каждой раздачи (положительный)
     * @param baseSeed      базовое зерно: одно зерно — одна и та же симуляция
     * @throws IllegalArgumentException если стратегий слишком мало или много, названия повторяются
     *                                  или стек не положителен
     */
    public Simulation(List<Strategy> strategies, Blinds blinds, int startingStack, long baseSeed) {
        if (strategies.size() < Position.MIN_PLAYERS || strategies.size() > Position.MAX_PLAYERS) {
            throw new IllegalArgumentException("Стратегий должно быть от " + Position.MIN_PLAYERS + " до "
                    + Position.MAX_PLAYERS + ": " + strategies.size());
        }
        if (new HashSet<>(strategies.stream().map(Strategy::name).toList()).size() != strategies.size()) {
            throw new IllegalArgumentException("Названия стратегий должны различаться");
        }
        if (startingStack <= 0) {
            throw new IllegalArgumentException("Стартовый стек должен быть положительным: " + startingStack);
        }
        this.strategies = List.copyOf(strategies);
        this.blinds = Objects.requireNonNull(blinds, "blinds");
        this.startingStack = startingStack;
        this.baseSeed = baseSeed;
    }

    /**
     * Зерно раздачи: базовое зерно и номер, перемешанные (SplitMix64), чтобы соседние раздачи
     * не получали похожие последовательности.
     *
     * @param index номер раздачи
     * @return зерно генератора этой раздачи
     */
    public long handSeed(int index) {
        long z = baseSeed + (index + 1L) * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /**
     * Играет одну раздачу. Ничего не делит с другими раздачами (свой генератор, свои боты, свой стол),
     * поэтому метод можно вызывать из нескольких потоков.
     *
     * @param index номер раздачи (с нуля)
     * @return итог раздачи
     */
    public HandOutcome playHand(int index) {
        int seats = strategies.size();
        Random random = new Random(handSeed(index));
        List<Player> players = new ArrayList<>();
        List<Bot> bots = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int seat = 0; seat < seats; seat++) {
            Strategy strategy = strategies.get(Math.floorMod(seat + index, seats));
            names.add(strategy.name());
            players.add(new Player(seat, strategy.name(), startingStack));
            bots.add(strategy.factory().apply(random));
        }
        Table table = new Table(players, blinds, random);
        List<GameEvent> events = new ArrayList<>();
        new GameRunner(table, bots, events::add).playHand();
        return HandOutcome.of(index, names, Collections.nCopies(seats, startingStack), events);
    }

    /**
     * Играет раздачи по очереди в одном потоке и собирает статистику.
     *
     * @param hands сколько раздач сыграть (не меньше одной)
     * @return отчёт
     * @throws IllegalArgumentException если раздач меньше одной
     */
    public SimulationReport run(int hands) {
        return report(range(hands).mapToObj(this::playHand).toList());
    }

    /**
     * То же, что {@link #run(int)}, но раздачи считаются параллельно на всех ядрах (параллельный поток).
     * Отчёт получается точно такой же: раздачи не зависят друг от друга, а упорядоченный поток собирает
     * итоги в порядке номеров.
     *
     * @param hands сколько раздач сыграть (не меньше одной)
     * @return отчёт, равный отчёту {@link #run(int)}
     * @throws IllegalArgumentException если раздач меньше одной
     */
    public SimulationReport runParallel(int hands) {
        return report(range(hands).parallel().mapToObj(this::playHand).toList());
    }

    private static IntStream range(int hands) {
        if (hands < 1) {
            throw new IllegalArgumentException("Раздач должно быть не меньше одной: " + hands);
        }
        return IntStream.range(0, hands);
    }

    private SimulationReport report(List<HandOutcome> outcomes) {
        return SimulationReport.of(strategies.stream().map(Strategy::name).toList(), outcomes);
    }
}
