package ru.vsu.poker.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.action.Action;
import ru.vsu.poker.bot.Bot;
import ru.vsu.poker.bot.CallingStationBot;
import ru.vsu.poker.bot.RandomBot;
import ru.vsu.poker.card.Card;
import ru.vsu.poker.eval.HandCategory;
import ru.vsu.poker.event.GameEvent;
import ru.vsu.poker.event.GameEvent.BlindKind;
import ru.vsu.poker.game.Blinds;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.Table;
import ru.vsu.poker.sim.GameRunner;

/** Чтение и запись карт, действий и событий в JSON. */
class PokerJsonTest {

    private static List<Card> cards(String... texts) {
        return java.util.Arrays.stream(texts).map(Card::parse).toList();
    }

    @Test
    void cardIsWrittenAsTwoLetterString() {
        assertEquals("\"As\"", PokerJson.toJson(Card.parse("As")));
        assertEquals("\"Td\"", PokerJson.toJson(Card.parse("Td")));
    }

    @Test
    void cardRoundTrip() {
        for (String text : List.of("2c", "9h", "Td", "Js", "Qh", "Kd", "As")) {
            Card card = Card.parse(text);
            assertEquals(card, PokerJson.cardFromJson(PokerJson.toJson(card)));
        }
    }

    @Test
    void invalidCardIsRejected() {
        assertThrows(JsonFormatException.class, () -> PokerJson.cardFromJson("\"Zz\""));
        assertThrows(JsonFormatException.class, () -> PokerJson.cardFromJson("\"Asx\""));
        assertThrows(JsonFormatException.class, () -> PokerJson.cardFromJson("42"));
    }

    @Test
    void actionsHaveTypeField() {
        assertEquals("{\"type\":\"fold\"}", PokerJson.toJson(new Action.Fold()));
        assertEquals("{\"type\":\"check\"}", PokerJson.toJson(new Action.Check()));
        assertEquals("{\"type\":\"call\"}", PokerJson.toJson(new Action.Call()));
        assertEquals("{\"type\":\"allIn\"}", PokerJson.toJson(new Action.AllIn()));
        assertEquals("{\"type\":\"raise\",\"to\":40}", PokerJson.toJson(new Action.Raise(40)));
    }

    @Test
    void everyActionRoundTrips() {
        List<Action> actions = List.of(new Action.Fold(), new Action.Check(), new Action.Call(),
                new Action.Raise(120), new Action.AllIn());
        for (Action action : actions) {
            assertEquals(action, PokerJson.actionFromJson(PokerJson.toJson(action)));
        }
    }

    @Test
    void raiseWithNonPositiveAmountIsRejected() {
        assertThrows(JsonFormatException.class, () -> PokerJson.actionFromJson("{\"type\":\"raise\",\"to\":-5}"));
    }

    @Test
    void unknownActionTypeIsRejected() {
        assertThrows(JsonFormatException.class, () -> PokerJson.actionFromJson("{\"type\":\"bluff\"}"));
    }

    /** По одному событию каждого вида: если появится новый вид, его придётся добавить сюда и в примесь. */
    private static List<GameEvent> oneOfEach() {
        return List.of(
                new GameEvent.HandStarted(3, 1, List.of(1, 2, 0)),
                new GameEvent.BlindPosted(2, BlindKind.SMALL, 10),
                new GameEvent.BlindPosted(0, BlindKind.BIG, 20),
                new GameEvent.HoleCardsDealt(2, cards("As", "Kd")),
                new GameEvent.PlayerActed(1, new Action.Raise(60), 60),
                new GameEvent.PlayerActed(2, new Action.Fold(), 0),
                new GameEvent.BoardDealt("Флоп", cards("2c", "7h", "Td"), cards("2c", "7h", "Td")),
                new GameEvent.ShowdownReveal(0, cards("Ah", "Ad"), HandCategory.PAIR,
                        cards("Ah", "Ad", "Td", "7h", "2c")),
                new GameEvent.PotAwarded(0, 0, 140),
                new GameEvent.HandFinished(3));
    }

    @Test
    void everyEventTypeRoundTrips() {
        for (GameEvent event : oneOfEach()) {
            GameEvent back = PokerJson.eventFromJson(PokerJson.toJson(event));
            assertEquals(event, back);
        }
    }

    @Test
    void eventJsonContainsTypeAndReadableFields() {
        String json = PokerJson.toJson(new GameEvent.PlayerActed(1, new Action.Raise(60), 60));
        assertTrue(json.contains("\"type\":\"playerActed\""), json);
        assertTrue(json.contains("\"seat\":1"), json);
        assertTrue(json.contains("\"action\":{\"type\":\"raise\",\"to\":60}"), json);
    }

    @Test
    void eventListRoundTrips() {
        List<GameEvent> events = oneOfEach();
        assertEquals(events, PokerJson.eventsFromJson(PokerJson.eventsToJson(events)));
    }

    @Test
    void emptyEventListRoundTrips() {
        assertEquals(List.of(), PokerJson.eventsFromJson(PokerJson.eventsToJson(List.of())));
    }

    @Test
    void realGameRoundTripsAndIsReproducible() {
        List<GameEvent> first = playGame(2024);
        List<GameEvent> again = playGame(2024);
        assertTrue(first.size() > 50, "журнал партии должен быть непустым");
        assertEquals(first, PokerJson.eventsFromJson(PokerJson.eventsToJson(first)));
        // Одно зерно — один и тот же текст: иначе файл нельзя сравнивать и сохранять в репозиторий
        assertEquals(PokerJson.eventsToJson(first), PokerJson.eventsToJson(again));
        assertTrue(!PokerJson.eventsToJson(first).equals(PokerJson.eventsToJson(playGame(2025))),
                "разные зёрна должны давать разные партии");
    }

    @Test
    void unknownEventTypeIsRejected() {
        assertThrows(JsonFormatException.class, () -> PokerJson.eventFromJson("{\"type\":\"earthquake\"}"));
    }

    @Test
    void eventWithoutTypeIsRejected() {
        assertThrows(JsonFormatException.class, () -> PokerJson.eventFromJson("{\"handNumber\":1}"));
    }

    @Test
    void unknownFieldIsRejected() {
        assertThrows(JsonFormatException.class, () -> PokerJson.eventFromJson(
                "{\"type\":\"handFinished\",\"handNumber\":1,\"extra\":true}"));
    }

    @Test
    void brokenJsonIsRejected() {
        assertThrows(JsonFormatException.class, () -> PokerJson.eventsFromJson("[{\"type\":"));
        assertThrows(JsonFormatException.class, () -> PokerJson.eventsFromJson("не json"));
        assertThrows(JsonFormatException.class, () -> PokerJson.eventsFromJson("{\"a\":1}"));
    }

    @Test
    void nullJsonIsRejected() {
        assertThrows(JsonFormatException.class, () -> PokerJson.eventFromJson("null"));
    }

    @Test
    void unknownEnumValueIsRejected() {
        assertThrows(JsonFormatException.class, () -> PokerJson.eventFromJson(
                "{\"type\":\"blindPosted\",\"seat\":0,\"kind\":\"HUGE\",\"amount\":5}"));
    }

    /** Играет партию из четырёх ботов и возвращает все события. */
    private static List<GameEvent> playGame(long seed) {
        Random random = new Random(seed);
        List<Player> players = new ArrayList<>();
        List<Bot> bots = new ArrayList<>();
        for (int seat = 0; seat < 4; seat++) {
            players.add(new Player(seat, "P" + seat, 1000));
            bots.add(seat % 2 == 0 ? new RandomBot(random) : new CallingStationBot());
        }
        Table table = new Table(players, new Blinds(10, 20), random);
        List<GameEvent> events = new ArrayList<>();
        new GameRunner(table, bots, events::add).playHands(10);
        return events;
    }
}
