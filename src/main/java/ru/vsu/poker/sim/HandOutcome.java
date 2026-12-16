package ru.vsu.poker.sim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import ru.vsu.poker.event.GameEvent;
import ru.vsu.poker.replay.HandReplayer;

/**
 * Итог одной раздачи для статистики. Строится только из событий раздачи, без стола и ботов.
 *
 * @param index    номер раздачи в симуляции (с нуля)
 * @param pot      размер банка: все фишки раздачи без неуравненной части самой большой ставки
 *                 (её возвращают владельцу, в споре она не участвовала)
 * @param showdown true, если раздача дошла до вскрытия карт
 * @param results  результаты игроков по местам
 */
public record HandOutcome(int index, int pot, boolean showdown, List<PlayerResult> results) {

    /**
     * Результат игрока в раздаче.
     *
     * @param strategy название стратегии игрока
     * @param wonPot   true, если игрок получил долю основного банка (при ничьей выигрывают все делившие банк)
     * @param net      прибыль в фишках: стек после раздачи минус стек до неё
     */
    public record PlayerResult(String strategy, boolean wonPot, int net) {
    }

    public HandOutcome {
        results = List.copyOf(results);
    }

    /**
     * Разбирает события одной раздачи.
     *
     * @param index          номер раздачи в симуляции
     * @param strategyBySeat название стратегии на каждом месте
     * @param startingStacks стеки по местам в начале раздачи
     * @param events         события раздачи от {@link GameEvent.HandStarted} до {@link GameEvent.HandFinished}
     * @return итог раздачи
     * @throws IllegalArgumentException если число мест не совпадает или события противоречивы
     */
    public static HandOutcome of(int index, List<String> strategyBySeat, List<Integer> startingStacks,
                                 List<GameEvent> events) {
        int seats = startingStacks.size();
        if (strategyBySeat.size() != seats) {
            throw new IllegalArgumentException("Стратегий (" + strategyBySeat.size()
                    + ") должно быть столько же, сколько мест (" + seats + ")");
        }
        List<Integer> finalStacks = HandReplayer.replay(startingStacks, events).stacks();

        int[] contributed = new int[seats];
        boolean[] wonMainPot = new boolean[seats];
        boolean showdown = false;
        for (GameEvent event : events) {
            if (event instanceof GameEvent.BlindPosted e) {
                contributed[e.seat()] += e.amount();
            } else if (event instanceof GameEvent.PlayerActed e) {
                contributed[e.seat()] += e.paid();
            } else if (event instanceof GameEvent.ShowdownReveal) {
                showdown = true;
            } else if (event instanceof GameEvent.PotAwarded e && e.potIndex() == 0) {
                wonMainPot[e.seat()] = true;
            }
        }

        List<Integer> sorted = new ArrayList<>();
        int total = 0;
        for (int c : contributed) {
            sorted.add(c);
            total += c;
        }
        sorted.sort(Comparator.reverseOrder());
        int uncalled = sorted.get(0) - sorted.get(1);

        List<PlayerResult> results = new ArrayList<>();
        for (int seat = 0; seat < seats; seat++) {
            results.add(new PlayerResult(strategyBySeat.get(seat), wonMainPot[seat],
                    finalStacks.get(seat) - startingStacks.get(seat)));
        }
        return new HandOutcome(index, total - uncalled, showdown, results);
    }
}
