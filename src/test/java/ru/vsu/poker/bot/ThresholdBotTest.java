package ru.vsu.poker.bot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.action.Action;
import ru.vsu.poker.card.Card;
import ru.vsu.poker.card.Deck;
import ru.vsu.poker.event.GameEvent;
import ru.vsu.poker.game.Blinds;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.PlayerView;
import ru.vsu.poker.game.Position;
import ru.vsu.poker.game.Table;
import ru.vsu.poker.sim.GameRunner;

/** Бот с порогом входа в банк: решения, размер повышения, границы порогов и игра целой партии. */
class ThresholdBotTest {

    private static List<Card> cards(String text) {
        List<Card> result = new ArrayList<>();
        for (int i = 0; i < text.length(); i += 2) {
            result.add(Card.parse(text.substring(i, i + 2)));
        }
        return result;
    }

    /** Снимок стола, собранный вручную: для бота это ровно то, что он видит. */
    private static PlayerView view(String hole, String board, int stack, int roundBet, int currentBet,
                                   int minRaiseTo, int pot) {
        return new PlayerView(0, "Bot", Position.BUTTON, cards(hole), cards(board),
                board.isEmpty() ? "Префлоп" : "Флоп", stack, roundBet, 0, currentBet,
                Math.max(0, currentBet - roundBet), minRaiseTo, pot, 20, List.of());
    }

    /** Префлоп: нужно доплатить 20 до большого блайнда, банк 30. */
    private static PlayerView facingBlind(String hole) {
        return view(hole, "", 1000, 0, 20, 40, 30);
    }

    @Test
    void weakHandFoldsWhenFacingBet() {
        assertEquals(new Action.Fold(), new ThresholdBot(0.2, 0.7).decide(facingBlind("7c2d")));
    }

    @Test
    void weakHandChecksWhenItIsFree() {
        PlayerView free = view("7c2d", "", 980, 20, 20, 40, 60);   // большой блайнд, все уравняли
        assertEquals(new Action.Check(), new ThresholdBot(0.2, 0.7).decide(free));
    }

    @Test
    void mediumHandCallsFacingBetAndChecksOtherwise() {
        ThresholdBot bot = new ThresholdBot(0.35, 0.9);
        assertEquals(new Action.Call(), bot.decide(facingBlind("KhQd")));
        assertEquals(new Action.Check(), bot.decide(view("KhQd", "", 980, 20, 20, 40, 60)));
    }

    @Test
    void strongHandRaisesByHalfThePotButNotBelowMinimum() {
        // Банк 30: 20 + 15 = 35 меньше минимального повышения, поэтому ставка до 40
        assertEquals(new Action.Raise(40), new ThresholdBot(0.3, 0.7).decide(facingBlind("AsAd")));
        // Банк 200, ставка 40: 40 + 100 = 140 больше минимального повышения (80)
        PlayerView bigPot = view("AsAd", "", 1000, 0, 40, 80, 200);
        assertEquals(new Action.Raise(140), new ThresholdBot(0.3, 0.7).decide(bigPot));
    }

    @Test
    void raiseIsCappedByTheStack() {
        PlayerView shortStack = view("AsAd", "", 100, 0, 40, 80, 200);
        assertEquals(new Action.Raise(100), new ThresholdBot(0.3, 0.7).decide(shortStack));
    }

    @Test
    void raiseCountsWhatPlayerAlreadyPutInThisRound() {
        // Уже внесено 20, стек 100: можно довести ставку до 120
        PlayerView v = view("AsAd", "", 100, 20, 40, 80, 400);
        assertEquals(new Action.Raise(120), new ThresholdBot(0.3, 0.7).decide(v));
    }

    @Test
    void callsInsteadOfRaisingWhenStackIsTooShortForMinimumRaise() {
        PlayerView v = view("AsAd", "", 30, 0, 20, 40, 30);
        assertEquals(new Action.Call(), new ThresholdBot(0.3, 0.7).decide(v));
    }

    @Test
    void entryThresholdIsInclusiveAndSeparatesPlayFromFold() {
        PlayerView v = facingBlind("KhQd");
        double strength = HandStrength.of(v.holeCards(), v.board());
        assertEquals(new Action.Call(), new ThresholdBot(strength, 1.0).decide(v), "ровно на пороге — играет");
        assertEquals(new Action.Call(), new ThresholdBot(strength - 0.01, 1.0).decide(v));
        assertEquals(new Action.Fold(), new ThresholdBot(strength + 0.01, 1.0).decide(v));
    }

    @Test
    void raiseThresholdSeparatesCallFromRaise() {
        PlayerView v = facingBlind("AsKs");
        double strength = HandStrength.of(v.holeCards(), v.board());
        assertTrue(new ThresholdBot(0.1, strength).decide(v) instanceof Action.Raise);
        assertEquals(new Action.Call(), new ThresholdBot(0.1, strength + 0.01).decide(v));
    }

    @Test
    void raiseThresholdAboveOneMeansNeverRaise() {
        assertEquals(new Action.Call(), new ThresholdBot(0.1, 2.0).decide(facingBlind("AsAd")));
    }

    @Test
    void usesTheBoardAfterTheFlop() {
        ThresholdBot bot = new ThresholdBot(0.3, 0.7);
        PlayerView flush = view("AsKs", "2s7sTs", 900, 0, 60, 120, 200);
        PlayerView nothing = view("AdKc", "2s7h9c", 900, 0, 60, 120, 200);
        assertTrue(bot.decide(flush) instanceof Action.Raise);
        assertEquals(new Action.Fold(), bot.decide(nothing));
        assertEquals(new Action.Check(), bot.decide(view("AdKc", "2s7h9c", 900, 0, 0, 20, 200)));
    }

    @Test
    void rejectedRaiseIsNotRepeatedOnTheNextDecision() {
        ThresholdBot bot = new ThresholdBot(0.3, 0.7);
        PlayerView v = facingBlind("AsAd");
        assertTrue(bot.decide(v) instanceof Action.Raise);
        bot.rejected("повышать нельзя");
        assertEquals(new Action.Call(), bot.decide(v), "после отказа играет без повышения");
        assertTrue(bot.decide(v) instanceof Action.Raise, "а на следующем ходу снова повышает");
    }

    @Test
    void sameSituationGivesSameDecision() {
        ThresholdBot bot = ThresholdBot.tight();
        PlayerView v = facingBlind("QsJd");
        Action first = bot.decide(v);
        for (int i = 0; i < 100; i++) {
            assertEquals(first, bot.decide(v));
        }
    }

    @Test
    void thresholdsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new ThresholdBot(-0.1, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new ThresholdBot(1.1, 2.0));
        assertThrows(IllegalArgumentException.class, () -> new ThresholdBot(0.5, 0.4));
        assertThrows(IllegalArgumentException.class, () -> new ThresholdBot(Double.NaN, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new ThresholdBot(0.5, Double.NaN));
    }

    @Test
    void presetsDifferInPickiness() {
        assertTrue(ThresholdBot.tight().entryThreshold() > ThresholdBot.aggressive().entryThreshold());
        assertTrue(ThresholdBot.aggressive().entryThreshold() > ThresholdBot.loose().entryThreshold());
        assertTrue(ThresholdBot.aggressive().raiseThreshold() < ThresholdBot.tight().raiseThreshold());
    }

    @Test
    void botIsNotInteractive() {
        assertFalse(ThresholdBot.tight().isInteractive());
    }

    @Test
    void chosenActionIsLegalAtTheRealTable() {
        // Фиксированная колода: кнопка (место 0) получает тузов и ходит первой
        List<Player> players = List.of(new Player(0, "A", 1000), new Player(1, "B", 1000), new Player(2, "C", 1000));
        // Порядок сдачи для трёх игроков: места 1, 2, 0 по кругу, две карты каждому, затем общие карты.
        // Место 0 получает третью и шестую карты колоды.
        List<Card> order = cards("Ks" + "7c" + "As" + "Qs" + "7d" + "Ad" + "9h8h7h6h5h");
        Table t = new Table(players, new Blinds(10, 20), () -> new Deck(order));
        t.startHand();
        PlayerView v = t.viewOf(t.currentPlayer());
        assertEquals(cards("AsAd"), v.holeCards());
        Action action = new ThresholdBot(0.3, 0.7).decide(v);
        assertEquals(new Action.Raise(40), action);
        t.act(action);   // не должно бросить исключение
        assertEquals(40, t.currentBet());
    }

    /** Бот-обёртка: считает, сколько раз стол отклонил его ход. */
    private static final class Counting implements Bot {
        private final Bot inner;
        int rejections;

        Counting(Bot inner) {
            this.inner = inner;
        }

        @Override
        public Action decide(PlayerView view) {
            return inner.decide(view);
        }

        @Override
        public void rejected(String reason) {
            rejections++;
            inner.rejected(reason);
        }
    }

    private static Table bigTable(long seed, int players) {
        List<Player> list = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            list.add(new Player(i, "P" + i, 100_000));
        }
        return new Table(list, new Blinds(10, 20), new Random(seed));
    }

    private static List<GameEvent> play(long seed, List<Bot> bots, int hands) {
        Table t = bigTable(seed, bots.size());
        List<GameEvent> log = new ArrayList<>();
        new GameRunner(t, bots, log::add).playHands(hands);
        return log;
    }

    private static long folds(List<GameEvent> log) {
        return log.stream()
                .filter(e -> e instanceof GameEvent.PlayerActed a && a.action() instanceof Action.Fold)
                .count();
    }

    @Test
    void fullGameKeepsChipsAndNeverNeedsTheSafetyNet() {
        Random random = new Random(21);
        List<Player> players = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            players.add(new Player(i, "P" + i, 1000));
        }
        Table table = new Table(players, new Blinds(10, 20), random);
        List<Counting> bots = List.of(new Counting(ThresholdBot.tight()), new Counting(ThresholdBot.loose()),
                new Counting(ThresholdBot.aggressive()), new Counting(new CallingStationBot()));
        int played = new GameRunner(table, new ArrayList<Bot>(bots), e -> { }).playHands(300);
        assertTrue(played > 10, "сыграно раздач: " + played);
        assertEquals(4000, players.stream().mapToInt(Player::stack).sum());
        int rejections = bots.stream().mapToInt(b -> b.rejections).sum();
        assertEquals(0, rejections, "бот не должен делать недопустимых ходов");
    }

    @Test
    void sameSeedGivesTheSameGameBecauseBotsAreDeterministic() {
        List<GameEvent> first = play(5, List.of(ThresholdBot.tight(), ThresholdBot.loose(),
                ThresholdBot.aggressive(), new CallingStationBot()), 100);
        List<GameEvent> again = play(5, List.of(ThresholdBot.tight(), ThresholdBot.loose(),
                ThresholdBot.aggressive(), new CallingStationBot()), 100);
        List<GameEvent> other = play(6, List.of(ThresholdBot.tight(), ThresholdBot.loose(),
                ThresholdBot.aggressive(), new CallingStationBot()), 100);
        assertEquals(first, again);
        assertNotEquals(first, other);
    }

    @Test
    void tightBotsFoldMuchMoreOftenThanLooseBots() {
        long tight = folds(play(8, List.of(ThresholdBot.tight(), ThresholdBot.tight(), ThresholdBot.tight(),
                ThresholdBot.tight()), 200));
        long loose = folds(play(8, List.of(ThresholdBot.loose(), ThresholdBot.loose(), ThresholdBot.loose(),
                ThresholdBot.loose()), 200));
        assertTrue(tight > loose, "осторожные сбросили " + tight + ", свободные " + loose);
    }
}
