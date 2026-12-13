package ru.vsu.poker.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.action.Action;
import ru.vsu.poker.action.IllegalActionException;
import ru.vsu.poker.bot.Bot;
import ru.vsu.poker.bot.CallingStationBot;
import ru.vsu.poker.bot.RandomBot;
import ru.vsu.poker.card.Card;
import ru.vsu.poker.event.GameEvent;
import ru.vsu.poker.event.HandLog;
import ru.vsu.poker.game.Blinds;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.Table;
import ru.vsu.poker.json.PokerJson;
import ru.vsu.poker.sim.GameRunner;

/** Повтор партии по журналу должен давать ту же позицию, что и живой стол. */
class HandReplayerTest {
    private static final int PLAYERS = 4;
    private static final int STACK = 1000;

    private static List<Player> newPlayers() {
        List<Player> players = new ArrayList<>();
        for (int seat = 0; seat < PLAYERS; seat++) {
            players.add(new Player(seat, "P" + seat, STACK));
        }
        return players;
    }

    private static List<Integer> startingStacks() {
        return java.util.Collections.nCopies(PLAYERS, STACK);
    }

    /** Ход со случайной агрессией: часто доходит до побочных банков и ва-банков. */
    private static Action choose(Table t, Random r) {
        int roll = r.nextInt(10);
        if (roll == 0) {
            return new Action.Fold();
        }
        if (roll == 1) {
            return new Action.AllIn();
        }
        if (roll <= 3) {
            return new Action.Raise(t.minRaiseTo());
        }
        return safe(t);
    }

    private static Action safe(Table t) {
        return t.amountToCall(t.currentPlayer()) == 0 ? new Action.Check() : new Action.Call();
    }

    private static void act(Table t, Random r, List<GameEvent> log) {
        try {
            log.addAll(t.act(choose(t, r)));
        } catch (IllegalActionException e) {
            log.addAll(t.act(safe(t)));
        }
    }

    @Test
    void emptyLogGivesInitialPosition() {
        ReplayedPosition p = HandReplayer.replay(startingStacks(), List.of());
        assertEquals(0, p.handNumber());
        assertEquals(-1, p.button());
        assertEquals(startingStacks(), p.stacks());
        assertEquals(List.of(), p.board());
        assertFalse(p.handOver());
    }

    @Test
    void emptyLogMatchesFreshTable() {
        Table table = new Table(newPlayers(), new Blinds(10, 20), new Random(1));
        assertEquals(ReplayedPosition.of(table), HandReplayer.replay(startingStacks(), List.of()));
    }

    @Test
    void replayMatchesTableAfterEveryEvent() {
        for (long seed : new long[] {1, 2, 3, 42, 2024}) {
            Table table = new Table(newPlayers(), new Blinds(10, 20), new Random(seed));
            Random chooser = new Random(seed + 100);
            List<GameEvent> log = new ArrayList<>();
            for (int hand = 0; hand < 30; hand++) {
                if (table.players().stream().filter(p -> p.stack() > 0).count() < 2) {
                    break;
                }
                log.addAll(table.startHand());
                assertEquals(ReplayedPosition.of(table), HandReplayer.replay(startingStacks(), log),
                        "seed " + seed + ", после начала раздачи " + hand);
                while (!table.isHandOver()) {
                    act(table, chooser, log);
                    assertEquals(ReplayedPosition.of(table), HandReplayer.replay(startingStacks(), log),
                            "seed " + seed + ", раздача " + hand + ", событий " + log.size());
                }
            }
        }
    }

    @Test
    void replayKeepsTotalChips() {
        HandLog log = playGame(5, 40);
        ReplayedPosition p = HandReplayer.replay(startingStacks(), log.events());
        assertEquals(PLAYERS * STACK, p.stacks().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void replayOfFinishedGameMatchesTable() {
        TableAndLog played = tableWithLog(9, 25);
        ReplayedPosition replayed = HandReplayer.replay(startingStacks(), played.log().events());
        assertEquals(ReplayedPosition.of(played.table()), replayed);
        assertTrue(replayed.handOver());
    }

    @Test
    void replayAfterJsonRoundTripGivesSamePosition() {
        TableAndLog played = tableWithLog(77, 30);
        String json = PokerJson.eventsToJson(played.log().events());
        List<GameEvent> restored = PokerJson.eventsFromJson(json);
        assertEquals(ReplayedPosition.of(played.table()), HandReplayer.replay(startingStacks(), restored));
    }

    @Test
    void sameSeedGivesSameReplay() {
        ReplayedPosition a = HandReplayer.replay(startingStacks(), playGame(123, 20).events());
        ReplayedPosition b = HandReplayer.replay(startingStacks(), playGame(123, 20).events());
        assertEquals(a, b);
        assertFalse(a.equals(HandReplayer.replay(startingStacks(), playGame(124, 20).events())),
                "другое зерно — другая партия");
    }

    @Test
    void replayDoesNotChangeInput() {
        List<GameEvent> events = List.copyOf(playGame(8, 10).events());
        List<Integer> stacks = new ArrayList<>(startingStacks());
        HandReplayer.replay(stacks, events);
        assertEquals(startingStacks(), stacks);
    }

    @Test
    void holeCardsAndBoardComeFromLastHand() {
        List<GameEvent> events = List.of(
                new GameEvent.HandStarted(1, 0, List.of(0, 1)),
                new GameEvent.HoleCardsDealt(0, List.of(Card.parse("As"), Card.parse("Ks"))),
                new GameEvent.BoardDealt("Флоп", cards("2c", "3d", "4h"), cards("2c", "3d", "4h")),
                new GameEvent.HandFinished(1),
                new GameEvent.HandStarted(2, 1, List.of(1, 0)),
                new GameEvent.HoleCardsDealt(1, List.of(Card.parse("Qh"), Card.parse("Qd"))));
        ReplayedPosition p = HandReplayer.replay(List.of(100, 100), events);
        assertEquals(2, p.handNumber());
        assertEquals(1, p.button());
        assertEquals(List.of(), p.board());
        assertEquals(java.util.Map.of(1, cards("Qh", "Qd")), p.holeCards());
        assertFalse(p.handOver());
    }

    @Test
    void blindsAndBetsAreTakenFromStacksAndPotsAreAdded() {
        List<GameEvent> events = List.of(
                new GameEvent.HandStarted(1, 0, List.of(0, 1)),
                new GameEvent.BlindPosted(0, GameEvent.BlindKind.SMALL, 10),
                new GameEvent.BlindPosted(1, GameEvent.BlindKind.BIG, 20),
                new GameEvent.PlayerActed(0, new Action.Call(), 10),
                new GameEvent.PotAwarded(0, 1, 40),
                new GameEvent.HandFinished(1));
        assertEquals(List.of(80, 120), HandReplayer.replay(List.of(100, 100), events).stacks());
    }

    @Test
    void unknownSeatIsRejected() {
        List<GameEvent> events = List.of(
                new GameEvent.HandStarted(1, 0, List.of(0, 1)),
                new GameEvent.PotAwarded(0, 7, 40));
        assertThrows(IllegalArgumentException.class, () -> HandReplayer.replay(List.of(100, 100), events));
    }

    @Test
    void stackBelowZeroIsRejected() {
        List<GameEvent> events = List.of(
                new GameEvent.HandStarted(1, 0, List.of(0, 1)),
                new GameEvent.BlindPosted(0, GameEvent.BlindKind.SMALL, 500));
        assertThrows(IllegalArgumentException.class, () -> HandReplayer.replay(List.of(100, 100), events));
    }

    @Test
    void eventBeforeHandStartIsRejected() {
        List<GameEvent> events = List.of(new GameEvent.BlindPosted(0, GameEvent.BlindKind.SMALL, 10));
        assertThrows(IllegalArgumentException.class, () -> HandReplayer.replay(List.of(100, 100), events));
    }

    @Test
    void negativeStartingStackIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> HandReplayer.replay(List.of(100, -1), List.of()));
    }

    @Test
    void tamperedLogGivesDifferentPosition() {
        TableAndLog played = tableWithLog(31, 10);
        List<GameEvent> tampered = new ArrayList<>(played.log().events());
        int index = -1;
        for (int i = 0; i < tampered.size(); i++) {
            if (tampered.get(i) instanceof GameEvent.PotAwarded) {
                index = i;
                break;
            }
        }
        GameEvent.PotAwarded original = (GameEvent.PotAwarded) tampered.get(index);
        tampered.set(index, new GameEvent.PotAwarded(original.potIndex(), original.seat(), original.amount() + 1));
        assertFalse(ReplayedPosition.of(played.table()).equals(HandReplayer.replay(startingStacks(), tampered)));
    }

    private record TableAndLog(Table table, HandLog log) {
    }

    private static HandLog playGame(long seed, int hands) {
        return tableWithLog(seed, hands).log();
    }

    private static TableAndLog tableWithLog(long seed, int hands) {
        Random random = new Random(seed);
        List<Player> players = newPlayers();
        List<Bot> bots = new ArrayList<>();
        for (int seat = 0; seat < PLAYERS; seat++) {
            bots.add(seat % 2 == 0 ? new RandomBot(random) : new CallingStationBot());
        }
        Table table = new Table(players, new Blinds(10, 20), random);
        HandLog log = new HandLog();
        new GameRunner(table, bots, log).playHands(hands);
        return new TableAndLog(table, log);
    }

    private static List<Card> cards(String... texts) {
        return java.util.Arrays.stream(texts).map(Card::parse).toList();
    }
}
