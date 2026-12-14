package ru.vsu.poker.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.action.Action;
import ru.vsu.poker.card.Card;

/** Снимок стола глазами игрока: что в нём есть и, главное, чего в нём нет. */
class PlayerViewTest {

    private static Table started(int players) {
        List<Player> list = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            list.add(new Player(i, "P" + i, 1000));
        }
        Table t = new Table(list, new Blinds(10, 20), new Random(1));
        t.startHand();
        return t;
    }

    @Test
    void viewShowsOwnSituationBeforeTheFlop() {
        Table t = started(3);
        Player me = t.currentPlayer();          // кнопка ходит первой: ей нужно уравнять 20
        PlayerView v = t.viewOf(me);
        assertEquals(me.seat(), v.seat());
        assertEquals(me.name(), v.name());
        assertEquals(Position.BUTTON, v.position());
        assertEquals(me.holeCards(), v.holeCards());
        assertEquals(List.of(), v.board());
        assertEquals("Префлоп", v.phaseName());
        assertEquals(1000, v.stack());
        assertEquals(0, v.roundBet());
        assertEquals(0, v.contributed());
        assertEquals(20, v.currentBet());
        assertEquals(20, v.amountToCall());
        assertEquals(40, v.minRaiseTo());
        assertEquals(30, v.pot());
        assertEquals(20, v.bigBlind());
    }

    @Test
    void opponentsFollowTheViewerAndShowPublicInfo() {
        Table t = started(3);
        PlayerView v = t.viewOf(t.players().get(0));
        assertEquals(2, v.opponents().size());
        PlayerView.Opponent smallBlind = v.opponents().get(0);
        PlayerView.Opponent bigBlind = v.opponents().get(1);
        assertEquals(1, smallBlind.seat());
        assertEquals(Position.SMALL_BLIND, smallBlind.position());
        assertEquals(990, smallBlind.stack());
        assertEquals(10, smallBlind.roundBet());
        assertEquals(2, bigBlind.seat());
        assertEquals(Position.BIG_BLIND, bigBlind.position());
        assertEquals(980, bigBlind.stack());
        assertEquals(20, bigBlind.contributed());
        assertFalse(smallBlind.folded());
        assertFalse(smallBlind.allIn());
    }

    @Test
    void opponentsOrderStartsAfterTheViewer() {
        Table t = started(4);
        PlayerView v = t.viewOf(t.players().get(2));
        assertEquals(List.of(3, 0, 1), v.opponents().stream().map(PlayerView.Opponent::seat).toList());
    }

    @Test
    void viewDoesNotContainPlayerOrTableObjects() {
        // Если бы в снимке лежал Player или Table, бот мог бы дойти до чужих карт
        Pattern forbidden = Pattern.compile("ru\\.vsu\\.poker\\.game\\.(Player|Table)\\b");
        for (Class<?> type : new Class<?>[] {PlayerView.class, PlayerView.Opponent.class}) {
            for (RecordComponent c : type.getRecordComponents()) {
                assertFalse(forbidden.matcher(c.getGenericType().getTypeName()).find(),
                        type.getSimpleName() + "." + c.getName() + " : " + c.getGenericType().getTypeName());
            }
        }
    }

    @Test
    void opponentsHaveNoCardsAtAll() {
        for (RecordComponent c : PlayerView.Opponent.class.getRecordComponents()) {
            assertFalse(c.getGenericType().getTypeName().contains(Card.class.getName()),
                    "у соперника не должно быть карт: " + c.getName());
        }
    }

    @Test
    void viewIsASnapshotAndDoesNotFollowTheTable() {
        Table t = started(3);
        PlayerView before = t.viewOf(t.currentPlayer());
        t.act(new Action.Call());
        assertEquals(20, before.amountToCall());
        assertEquals(30, before.pot());
        assertEquals(50, t.viewOf(t.currentPlayer()).pot());
    }

    @Test
    void viewListsCannotBeChanged() {
        Table t = started(3);
        PlayerView v = t.viewOf(t.currentPlayer());
        assertThrows(UnsupportedOperationException.class, () -> v.holeCards().clear());
        assertThrows(UnsupportedOperationException.class, () -> v.board().clear());
        assertThrows(UnsupportedOperationException.class, () -> v.opponents().clear());
    }

    @Test
    void viewAfterTheFlopHasBoardAndFreshRound() {
        Table t = started(3);
        t.act(new Action.Call());   // кнопка уравнивает
        t.act(new Action.Call());   // малый блайнд доплачивает
        t.act(new Action.Check());  // большой блайнд проверяет
        PlayerView v = t.viewOf(t.currentPlayer());
        assertEquals("Флоп", v.phaseName());
        assertEquals(3, v.board().size());
        assertEquals(t.community(), v.board());
        assertEquals(0, v.roundBet());
        assertEquals(0, v.amountToCall());
        assertEquals(60, v.pot());
        assertTrue(v.canCheck());
    }

    @Test
    void foldedAndAllInOpponentsAreMarked() {
        Table t = started(3);
        t.act(new Action.AllIn());   // кнопка идёт ва-банк
        t.act(new Action.Fold());    // малый блайнд сбрасывает
        PlayerView v = t.viewOf(t.currentPlayer());   // ход большого блайнда
        PlayerView.Opponent button = v.opponents().stream().filter(o -> o.seat() == 0).findFirst().orElseThrow();
        PlayerView.Opponent smallBlind = v.opponents().stream().filter(o -> o.seat() == 1).findFirst().orElseThrow();
        assertTrue(button.allIn());
        assertEquals(0, button.stack());
        assertTrue(smallBlind.folded());
        assertEquals(1, v.opponentsInGame());
    }

    @Test
    void canCheckAndCanRaiseFollowTheSituation() {
        Table t = started(3);
        PlayerView facingBlind = t.viewOf(t.currentPlayer());
        assertFalse(facingBlind.canCheck());
        assertTrue(facingBlind.canRaise());
        Player shortStack = new Player(0, "S", 30);
        Table small = new Table(List.of(shortStack, new Player(1, "B", 1000), new Player(2, "C", 1000)),
                new Blinds(10, 20), new Random(1));
        small.startHand();
        PlayerView v = small.viewOf(small.currentPlayer());
        assertEquals(30, v.stack());
        assertFalse(v.canRaise(), "до 40 нужно 40 фишек, а есть 30");
    }

    @Test
    void headsUpPositions() {
        Table t = started(2);
        PlayerView button = t.viewOf(t.currentPlayer());
        assertEquals(Position.BUTTON_SMALL_BLIND, button.position());
        assertEquals(Position.BIG_BLIND, button.opponents().get(0).position());
    }

    @Test
    void viewRequiresHandInProgress() {
        Table t = new Table(List.of(new Player(0, "A", 1000), new Player(1, "B", 1000)),
                new Blinds(10, 20), new Random(1));
        assertThrows(IllegalStateException.class, () -> t.viewOf(t.players().get(0)));
    }

    @Test
    void playerOutOfHandHasNoView() {
        Player broke = new Player(2, "Broke", 0);
        Table t = new Table(List.of(new Player(0, "A", 1000), new Player(1, "B", 1000), broke),
                new Blinds(10, 20), new Random(1));
        t.startHand();
        assertThrows(IllegalArgumentException.class, () -> t.viewOf(broke));
    }
}
