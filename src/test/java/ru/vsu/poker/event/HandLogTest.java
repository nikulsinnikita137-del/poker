package ru.vsu.poker.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.bot.Bot;
import ru.vsu.poker.bot.CallingStationBot;
import ru.vsu.poker.bot.RandomBot;
import ru.vsu.poker.game.Blinds;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.Table;
import ru.vsu.poker.sim.GameRunner;

/** Журнал партии: запись, срезы по раздачам, защита от изменений снаружи. */
class HandLogTest {

    /** Играет раздачи и пишет все события в журнал. */
    private static HandLog play(long seed, int hands) {
        Random random = new Random(seed);
        List<Player> players = new ArrayList<>();
        List<Bot> bots = new ArrayList<>();
        for (int seat = 0; seat < 4; seat++) {
            players.add(new Player(seat, "P" + seat, 1000));
            bots.add(seat % 2 == 0 ? new RandomBot(random) : new CallingStationBot());
        }
        HandLog log = new HandLog();
        new GameRunner(new Table(players, new Blinds(10, 20), random), bots, log).playHands(hands);
        return log;
    }

    @Test
    void newLogIsEmpty() {
        HandLog log = new HandLog();
        assertEquals(0, log.size());
        assertEquals(List.of(), log.events());
        assertEquals(0, log.handsStarted());
    }

    @Test
    void keepsEventsInOrder() {
        HandLog log = new HandLog();
        GameEvent first = new GameEvent.HandFinished(1);
        GameEvent second = new GameEvent.HandFinished(2);
        log.accept(first);
        log.accept(second);
        assertEquals(List.of(first, second), log.events());
        assertEquals(2, log.size());
    }

    @Test
    void addAllAppendsInOrder() {
        HandLog log = new HandLog(List.of(new GameEvent.HandFinished(1)));
        log.addAll(List.of(new GameEvent.HandFinished(2), new GameEvent.HandFinished(3)));
        assertEquals(3, log.size());
        assertEquals(new GameEvent.HandFinished(3), log.events().get(2));
    }

    @Test
    void nullEventIsRejected() {
        assertThrows(NullPointerException.class, () -> new HandLog().accept(null));
    }

    @Test
    void eventsCannotBeChangedFromOutside() {
        HandLog log = new HandLog();
        assertThrows(UnsupportedOperationException.class,
                () -> log.events().add(new GameEvent.HandFinished(1)));
    }

    @Test
    void constructorCopiesGivenEvents() {
        List<GameEvent> source = new ArrayList<>(List.of(new GameEvent.HandFinished(1)));
        HandLog log = new HandLog(source);
        source.add(new GameEvent.HandFinished(2));
        assertEquals(1, log.size());
    }

    @Test
    void handSliceStartsAndEndsWithHandEvents() {
        HandLog log = play(7, 5);
        assertEquals(5, log.handsStarted());
        for (int n = 1; n <= 5; n++) {
            List<GameEvent> hand = log.hand(n);
            assertTrue(hand.get(0) instanceof GameEvent.HandStarted, "раздача " + n + " начинается с HandStarted");
            assertEquals(new GameEvent.HandFinished(n), hand.get(hand.size() - 1));
        }
    }

    @Test
    void handSlicesTogetherCoverWholeLog() {
        HandLog log = play(11, 6);
        List<GameEvent> glued = new ArrayList<>();
        for (int n = 1; n <= log.handsStarted(); n++) {
            glued.addAll(log.hand(n));
        }
        assertEquals(log.events(), glued);
    }

    @Test
    void unfinishedHandRunsToEndOfLog() {
        HandLog log = new HandLog(List.of(
                new GameEvent.HandStarted(1, 0, List.of(0, 1)),
                new GameEvent.BlindPosted(0, GameEvent.BlindKind.SMALL, 10)));
        assertEquals(2, log.hand(1).size());
    }

    @Test
    void missingHandIsRejected() {
        HandLog log = play(3, 2);
        assertThrows(IllegalArgumentException.class, () -> log.hand(0));
        assertThrows(IllegalArgumentException.class, () -> log.hand(3));
    }
}
