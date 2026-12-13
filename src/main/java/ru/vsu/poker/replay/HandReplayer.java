package ru.vsu.poker.replay;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import ru.vsu.poker.card.Card;
import ru.vsu.poker.event.GameEvent;

/**
 * Повторяет партию по журналу событий, не обращаясь к столу, колоде и генератору случайных чисел.
 *
 * <p>Состояние получается как свёртка событий: блайнды и ставки списываются со стека, выигрыши
 * добавляются, карты берутся из событий раздачи. Поэтому правила игры при повторе не нужны,
 * а результат должен совпасть с тем, что было за столом.
 */
public final class HandReplayer {

    private HandReplayer() {
    }

    /**
     * Проигрывает журнал от начальных стеков.
     *
     * @param startingStacks стеки по местам на начало партии
     * @param events         события по порядку
     * @return позиция после последнего события
     * @throws IllegalArgumentException если журнал противоречив: неизвестное место, стек уходит в минус,
     *                                  событие раздачи без её начала
     */
    public static ReplayedPosition replay(List<Integer> startingStacks, List<GameEvent> events) {
        int[] stacks = new int[startingStacks.size()];
        for (int i = 0; i < stacks.length; i++) {
            if (startingStacks.get(i) < 0) {
                throw new IllegalArgumentException("Отрицательный начальный стек у места " + i);
            }
            stacks[i] = startingStacks.get(i);
        }
        int handNumber = 0;
        int button = -1;
        boolean handOver = false;
        List<Card> board = new ArrayList<>();
        Map<Integer, List<Card>> hole = new TreeMap<>();

        for (GameEvent event : events) {
            if (event instanceof GameEvent.HandStarted e) {
                handNumber = e.handNumber();
                button = e.button();
                handOver = false;
                board = new ArrayList<>();
                hole = new TreeMap<>();
            } else if (handNumber == 0) {
                throw new IllegalArgumentException("Событие раньше начала раздачи: " + event);
            } else if (event instanceof GameEvent.BlindPosted e) {
                spend(stacks, e.seat(), e.amount(), event);
            } else if (event instanceof GameEvent.HoleCardsDealt e) {
                checkSeat(stacks, e.seat(), event);
                hole.put(e.seat(), e.cards());
            } else if (event instanceof GameEvent.PlayerActed e) {
                spend(stacks, e.seat(), e.paid(), event);
            } else if (event instanceof GameEvent.BoardDealt e) {
                board = new ArrayList<>(e.board());
            } else if (event instanceof GameEvent.ShowdownReveal e) {
                checkSeat(stacks, e.seat(), event);
            } else if (event instanceof GameEvent.PotAwarded e) {
                checkSeat(stacks, e.seat(), event);
                stacks[e.seat()] += e.amount();
            } else if (event instanceof GameEvent.HandFinished) {
                handOver = true;
            } else {
                throw new IllegalArgumentException("Неизвестное событие: " + event);
            }
        }
        List<Integer> result = new ArrayList<>(stacks.length);
        for (int stack : stacks) {
            result.add(stack);
        }
        return new ReplayedPosition(handNumber, button, result, board, hole, handOver);
    }

    private static void spend(int[] stacks, int seat, int amount, GameEvent event) {
        checkSeat(stacks, seat, event);
        if (amount < 0 || amount > stacks[seat]) {
            throw new IllegalArgumentException("Журнал противоречив: у места " + seat + " стек "
                    + stacks[seat] + ", а в событии списывается " + amount + ": " + event);
        }
        stacks[seat] -= amount;
    }

    private static void checkSeat(int[] stacks, int seat, GameEvent event) {
        if (seat < 0 || seat >= stacks.length) {
            throw new IllegalArgumentException("В журнале место " + seat + ", а за столом мест: "
                    + stacks.length + ": " + event);
        }
    }
}
