package ru.vsu.poker.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.action.Action;
import ru.vsu.poker.card.Card;
import ru.vsu.poker.eval.HandCategory;
import ru.vsu.poker.event.GameEvent;

/** Итог раздачи считается только по журналу, поэтому проверяем его на журналах, написанных вручную. */
class HandOutcomeTest {
    private static final List<Integer> STACKS = List.of(100, 100, 100);
    private static final List<String> NAMES = List.of("A", "B", "C");

    private static List<GameEvent> blinds() {
        return List.of(
                new GameEvent.HandStarted(1, 0, List.of(0, 1, 2)),
                new GameEvent.BlindPosted(1, GameEvent.BlindKind.SMALL, 10),
                new GameEvent.BlindPosted(2, GameEvent.BlindKind.BIG, 20));
    }

    private static List<GameEvent> concat(List<GameEvent> head, GameEvent... tail) {
        List<GameEvent> all = new java.util.ArrayList<>(head);
        all.addAll(List.of(tail));
        return all;
    }

    @Test
    void foldsEndWithoutShowdownAndUncalledRaiseIsNotPartOfThePot() {
        List<GameEvent> events = concat(blinds(),
                new GameEvent.PlayerActed(0, new Action.Raise(60), 60),
                new GameEvent.PlayerActed(1, new Action.Fold(), 0),
                new GameEvent.PlayerActed(2, new Action.Fold(), 0),
                new GameEvent.PotAwarded(0, 0, 30),
                new GameEvent.PotAwarded(1, 0, 60),
                new GameEvent.HandFinished(1));

        HandOutcome outcome = HandOutcome.of(7, NAMES, STACKS, events);

        assertEquals(7, outcome.index());
        // внесено 60 + 10 + 20 = 90, из них 40 — неуравненная часть рейза
        assertEquals(50, outcome.pot());
        assertFalse(outcome.showdown());
        assertTrue(outcome.results().get(0).wonPot());
        assertFalse(outcome.results().get(1).wonPot());
        assertEquals(List.of(-10, -20), List.of(outcome.results().get(1).net(), outcome.results().get(2).net()));
        assertEquals(30, outcome.results().get(0).net());
    }

    @Test
    void showdownIsDetectedAndChoppedPotCountsForEveryWinner() {
        List<Card> hole = List.of(Card.parse("As"), Card.parse("Ks"));
        List<Card> five = List.of(Card.parse("As"), Card.parse("Ks"), Card.parse("Qs"), Card.parse("Js"),
                Card.parse("Ts"));
        List<GameEvent> events = concat(blinds(),
                new GameEvent.PlayerActed(0, new Action.Fold(), 0),
                new GameEvent.PlayerActed(1, new Action.Call(), 10),
                new GameEvent.PlayerActed(2, new Action.Check(), 0),
                new GameEvent.ShowdownReveal(1, hole, HandCategory.ROYAL_FLUSH, five),
                new GameEvent.ShowdownReveal(2, hole, HandCategory.ROYAL_FLUSH, five),
                new GameEvent.PotAwarded(0, 1, 20),
                new GameEvent.PotAwarded(0, 2, 20),
                new GameEvent.HandFinished(1));

        HandOutcome outcome = HandOutcome.of(0, NAMES, STACKS, events);

        assertEquals(40, outcome.pot());
        assertTrue(outcome.showdown());
        assertFalse(outcome.results().get(0).wonPot());
        assertTrue(outcome.results().get(1).wonPot());
        assertTrue(outcome.results().get(2).wonPot());
        assertEquals(0, outcome.results().get(1).net());
        assertEquals(0, outcome.results().get(2).net());
        assertEquals(0, outcome.results().get(0).net());
    }

    @Test
    void resultsCarryStrategyNamesBySeat() {
        List<GameEvent> events = concat(blinds(),
                new GameEvent.PlayerActed(0, new Action.Fold(), 0),
                new GameEvent.PlayerActed(1, new Action.Fold(), 0),
                new GameEvent.PotAwarded(0, 2, 30),
                new GameEvent.HandFinished(1));

        HandOutcome outcome = HandOutcome.of(0, List.of("X", "Y", "Z"), STACKS, events);

        assertEquals(List.of("X", "Y", "Z"),
                outcome.results().stream().map(HandOutcome.PlayerResult::strategy).toList());
        assertEquals(20, outcome.pot()); // 10 + 20, а 10 из большого блайнда не уравнены
    }

    @Test
    void mismatchedLineupIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> HandOutcome.of(0, List.of("A", "B"), STACKS, blinds()));
    }
}
