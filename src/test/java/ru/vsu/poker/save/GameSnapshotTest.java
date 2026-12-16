package ru.vsu.poker.save;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.bot.Bot;
import ru.vsu.poker.bot.CallingStationBot;
import ru.vsu.poker.bot.RandomBot;
import ru.vsu.poker.bot.ThresholdBot;
import ru.vsu.poker.event.GameEvent;
import ru.vsu.poker.event.HandLog;
import ru.vsu.poker.game.Blinds;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.Table;
import ru.vsu.poker.json.JsonFormatException;
import ru.vsu.poker.json.PokerJson;
import ru.vsu.poker.replay.HandReplayer;
import ru.vsu.poker.replay.ReplayedPosition;
import ru.vsu.poker.sim.CountingRandom;
import ru.vsu.poker.sim.GameRunner;

/** Снимок партии: сохранение между раздачами, продолжение «как будто не прерывали», защита от порчи. */
class GameSnapshotTest {
    private static final int PLAYERS = 4;
    private static final int STACK = 1000;

    private record Game(Table table, CountingRandom random, HandLog log, List<Integer> startingStacks) {
    }

    private static Game newGame(long seed) {
        CountingRandom random = new CountingRandom(seed);
        List<Player> players = new ArrayList<>();
        for (int seat = 0; seat < PLAYERS; seat++) {
            players.add(new Player(seat, "Игрок" + seat, STACK));
        }
        return new Game(new Table(players, new Blinds(10, 20), random), random, new HandLog(),
                java.util.Collections.nCopies(PLAYERS, STACK));
    }

    private static List<Bot> bots(String kind, Random random) {
        List<Bot> bots = new ArrayList<>();
        for (int seat = 0; seat < PLAYERS; seat++) {
            if (kind.equals("threshold")) {
                bots.add(switch (seat) {
                    case 0 -> ThresholdBot.tight();
                    case 1 -> ThresholdBot.loose();
                    case 2 -> ThresholdBot.aggressive();
                    default -> new CallingStationBot();
                });
            } else {
                bots.add(seat % 2 == 0 ? new RandomBot(random) : new CallingStationBot());
            }
        }
        return bots;
    }

    private static int play(Game game, String kind, int hands) {
        return new GameRunner(game.table, bots(kind, game.random), game.log).playHands(hands);
    }

    private static GameSnapshot snapshot(Game game, String kind) {
        return GameSnapshot.capture(kind, game.startingStacks, game.table, game.random, game.log);
    }

    private static Game restore(GameSnapshot snapshot) {
        GameSnapshot.Restored r = snapshot.restore();
        return new Game(r.table(), r.random(), r.log(),
                snapshot.players().stream().map(GameSnapshot.PlayerState::startingStack).toList());
    }

    private static List<Integer> stacks(Table table) {
        return table.players().stream().map(Player::stack).toList();
    }

    @Test
    void freshGameIsSavedAndRestored() {
        Game game = newGame(5);
        GameSnapshot snapshot = snapshot(game, "random");
        assertEquals(0, snapshot.handNumber());
        assertEquals(-1, snapshot.button());
        assertEquals(List.of(), snapshot.events());
        Game restored = restore(snapshot);
        assertEquals(stacks(game.table), stacks(restored.table));
        assertEquals(0, restored.table.handNumber());
        assertEquals(0, restored.random.draws());
    }

    @Test
    void snapshotKeepsEverythingNeededToContinue() {
        Game game = newGame(11);
        play(game, "random", 5);
        GameSnapshot snapshot = snapshot(game, "random");
        assertEquals("random", snapshot.bots());
        assertEquals(new Blinds(10, 20), snapshot.blinds());
        assertEquals(new GameSnapshot.RandomState(11, game.random.draws()), snapshot.random());
        assertEquals(5, snapshot.handNumber());
        assertEquals(game.table.button(), snapshot.button());
        assertEquals(PLAYERS, snapshot.players().size());
        assertEquals("Игрок2", snapshot.players().get(2).name());
        assertEquals(STACK, snapshot.players().get(2).startingStack());
        assertEquals(game.table.players().get(2).stack(), snapshot.players().get(2).stack());
        assertEquals(game.log.events(), snapshot.events());
    }

    @Test
    void jsonRoundTripGivesEqualSnapshot() {
        Game game = newGame(3);
        play(game, "threshold", 6);
        GameSnapshot snapshot = snapshot(game, "threshold");
        GameSnapshot back = PokerJson.fromJson(PokerJson.toPrettyJson(snapshot), GameSnapshot.class);
        assertEquals(snapshot, back);
    }

    @Test
    void restoredTableHasTheSameState() {
        Game game = newGame(21);
        play(game, "random", 7);
        Game restored = restore(snapshot(game, "random"));
        assertEquals(stacks(game.table), stacks(restored.table));
        assertEquals(game.table.button(), restored.table.button());
        assertEquals(game.table.handNumber(), restored.table.handNumber());
        assertEquals(game.random.draws(), restored.random.draws());
        assertEquals(game.log.events(), restored.log.events());
    }

    @Test
    void resumedGameIsIdenticalToAnUninterruptedOne() {
        for (String kind : List.of("random", "threshold")) {
            for (long seed : new long[] {1, 2, 3, 42}) {
                Game straight = newGame(seed);
                play(straight, kind, 10);

                Game first = newGame(seed);
                play(first, kind, 4);
                Game second = restore(snapshot(first, kind));
                play(second, kind, 6);

                String label = kind + ", зерно " + seed;
                assertEquals(straight.log.events(), second.log.events(), label);
                assertEquals(stacks(straight.table), stacks(second.table), label);
                assertEquals(straight.random.draws(), second.random.draws(), label);
                assertEquals(straight.table.handNumber(), second.table.handNumber(), label);
            }
        }
    }

    @Test
    void resumeGoesThroughJsonText() {
        Game straight = newGame(77);
        play(straight, "threshold", 9);

        Game first = newGame(77);
        play(first, "threshold", 4);
        String text = PokerJson.toPrettyJson(snapshot(first, "threshold"));
        Game second = restore(PokerJson.fromJson(text, GameSnapshot.class));
        play(second, "threshold", 5);

        assertEquals(straight.log.events(), second.log.events());
        assertEquals(stacks(straight.table), stacks(second.table));
    }

    @Test
    void gameCanBeSavedAndResumedSeveralTimes() {
        Game straight = newGame(8);
        play(straight, "random", 10);

        Game game = newGame(8);
        play(game, "random", 3);
        game = restore(snapshot(game, "random"));
        play(game, "random", 3);
        game = restore(snapshot(game, "random"));
        play(game, "random", 4);

        assertEquals(straight.log.events(), game.log.events());
        assertEquals(stacks(straight.table), stacks(game.table));
    }

    @Test
    void journalAfterResumeStillReplaysToTheLivePosition() {
        Game first = newGame(14);
        play(first, "random", 5);
        Game second = restore(snapshot(first, "random"));
        play(second, "random", 5);
        ReplayedPosition replayed = HandReplayer.replay(second.startingStacks, second.log.events());
        assertEquals(ReplayedPosition.of(second.table), replayed);
        assertEquals(10, second.log.handsStarted());
    }

    @Test
    void startingStacksSurviveResume() {
        Game first = newGame(2);
        play(first, "random", 3);
        Game second = restore(snapshot(first, "random"));
        play(second, "random", 2);
        GameSnapshot again = snapshot(second, "random");
        assertTrue(again.players().stream().allMatch(p -> p.startingStack() == STACK));
    }

    @Test
    void gameThatEndedBecauseOfBustIsSavedToo() {
        Game game = newGame(4);
        // Мало раздач хватает, чтобы кто-то остался без фишек при больших ставках: проверяем, что снимок не падает
        play(game, "random", 500);
        Game restored = restore(snapshot(game, "random"));
        assertEquals(stacks(game.table), stacks(restored.table));
        assertEquals(PLAYERS * STACK, stacks(restored.table).stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void cannotSaveInTheMiddleOfAHand() {
        Game game = newGame(6);
        play(game, "random", 2);
        game.log.addAll(game.table.startHand());
        assertThrows(IllegalStateException.class, () -> snapshot(game, "random"));
    }

    // ---- порча данных: такой снимок не должен ни создаваться, ни читаться ----

    private static GameSnapshot sample() {
        Game game = newGame(31);
        play(game, "random", 4);
        return snapshot(game, "random");
    }

    private static GameSnapshot with(GameSnapshot s, int version, GameSnapshot.RandomState random,
                                     List<GameSnapshot.PlayerState> players, int button, int handNumber,
                                     List<GameEvent> events) {
        return new GameSnapshot(version, s.bots(), s.blinds(), random, players, button, handNumber, events);
    }

    @Test
    void changedStackContradictsTheJournal() {
        GameSnapshot s = sample();
        List<GameSnapshot.PlayerState> players = new ArrayList<>(s.players());
        GameSnapshot.PlayerState p = players.get(0);
        players.set(0, new GameSnapshot.PlayerState(p.name(), p.startingStack(), p.stack() + 1));
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 1, s.random(), players, s.button(), s.handNumber(), s.events()));
    }

    @Test
    void changedStartingStackContradictsTheJournal() {
        GameSnapshot s = sample();
        List<GameSnapshot.PlayerState> players = new ArrayList<>(s.players());
        GameSnapshot.PlayerState p = players.get(1);
        players.set(1, new GameSnapshot.PlayerState(p.name(), p.startingStack() + 100, p.stack()));
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 1, s.random(), players, s.button(), s.handNumber(), s.events()));
    }

    @Test
    void wrongHandNumberOrButtonIsRejected() {
        GameSnapshot s = sample();
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 1, s.random(), s.players(), s.button(), s.handNumber() + 1, s.events()));
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 1, s.random(), s.players(), (s.button() + 1) % PLAYERS, s.handNumber(), s.events()));
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 1, s.random(), s.players(), -1, s.handNumber(), s.events()));
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 1, s.random(), s.players(), PLAYERS, s.handNumber(), s.events()));
    }

    @Test
    void journalCutInTheMiddleOfAHandIsRejected() {
        GameSnapshot s = sample();
        List<GameEvent> cut = s.events().subList(0, s.events().size() - 3);
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 1, s.random(), s.players(), s.button(), s.handNumber(), cut));
    }

    @Test
    void journalWithoutTheFirstHandIsRejected() {
        GameSnapshot s = sample();
        int secondHand = 0;
        for (int i = 1; i < s.events().size(); i++) {
            if (s.events().get(i) instanceof GameEvent.HandStarted) {
                secondHand = i;
                break;
            }
        }
        List<GameEvent> withoutFirst = s.events().subList(secondHand, s.events().size());
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 1, s.random(), s.players(), s.button(), s.handNumber(), withoutFirst));
    }

    @Test
    void emptyJournalDoesNotMatchPlayedGame() {
        GameSnapshot s = sample();
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 1, s.random(), s.players(), s.button(), s.handNumber(), List.of()));
    }

    @Test
    void unknownVersionIsRejected() {
        GameSnapshot s = sample();
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 2, s.random(), s.players(), s.button(), s.handNumber(), s.events()));
        assertThrows(IllegalArgumentException.class,
                () -> with(s, 0, s.random(), s.players(), s.button(), s.handNumber(), s.events()));
    }

    @Test
    void wrongNumberOfPlayersIsRejected() {
        GameSnapshot s = sample();
        assertThrows(IllegalArgumentException.class, () -> with(s, 1, s.random(),
                s.players().subList(0, 1), s.button(), s.handNumber(), s.events()));
        assertThrows(IllegalArgumentException.class, () -> with(s, 1, s.random(),
                List.of(), s.button(), s.handNumber(), s.events()));
    }

    @Test
    void negativeNumbersAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new GameSnapshot.RandomState(1, -1));
        assertThrows(IllegalArgumentException.class, () -> new GameSnapshot.PlayerState("A", -1, 0));
        assertThrows(IllegalArgumentException.class, () -> new GameSnapshot.PlayerState("A", 0, -1));
    }

    @Test
    void snapshotListsCannotBeChanged() {
        GameSnapshot s = sample();
        assertThrows(UnsupportedOperationException.class, () -> s.players().clear());
        assertThrows(UnsupportedOperationException.class, () -> s.events().clear());
    }

    @Test
    void tamperedJsonIsRejectedWhenRead() {
        GameSnapshot s = sample();
        String json = PokerJson.toPrettyJson(s);
        int stack = s.players().get(0).stack();
        String changed = json.replaceFirst("\"stack\" : " + stack, "\"stack\" : " + (stack + 1));
        assertNotEquals(json, changed, "тест должен действительно менять файл");
        assertThrows(JsonFormatException.class, () -> PokerJson.fromJson(changed, GameSnapshot.class));
    }

    @Test
    void jsonWithUnknownFieldOrMissingPartsIsRejected() {
        GameSnapshot s = sample();
        String json = PokerJson.toPrettyJson(s);
        assertThrows(JsonFormatException.class,
                () -> PokerJson.fromJson(json.replaceFirst("\\{", "{\"extra\":1,"), GameSnapshot.class));
        assertThrows(JsonFormatException.class,
                () -> PokerJson.fromJson("{\"version\":1}", GameSnapshot.class));
        assertThrows(JsonFormatException.class, () -> PokerJson.fromJson("[]", GameSnapshot.class));
        assertThrows(JsonFormatException.class, () -> PokerJson.fromJson("", GameSnapshot.class));
    }

    @Test
    void jsonWithOtherVersionIsRejected() {
        GameSnapshot s = sample();
        String json = PokerJson.toPrettyJson(s).replaceFirst("\"version\" : 1", "\"version\" : 99");
        assertThrows(JsonFormatException.class, () -> PokerJson.fromJson(json, GameSnapshot.class));
    }
}
