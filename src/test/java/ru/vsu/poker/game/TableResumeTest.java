package ru.vsu.poker.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.event.GameEvent;

/** Восстановление стола между раздачами. */
class TableResumeTest {
    private static final Blinds BLINDS = new Blinds(10, 20);

    private static List<Player> players(int... stacks) {
        List<Player> list = new ArrayList<>();
        for (int i = 0; i < stacks.length; i++) {
            list.add(new Player(i, "P" + i, stacks[i]));
        }
        return list;
    }

    @Test
    void resumedTableStartsTheNextHandAfterTheSavedOne() {
        Table table = Table.resume(players(500, 500, 500), BLINDS, new Random(1), 1, 4);
        assertEquals(4, table.handNumber());
        assertEquals(1, table.button());
        assertFalse(table.isHandOver() && table.phase() == null);
        GameEvent.HandStarted started = (GameEvent.HandStarted) table.startHand().get(0);
        assertEquals(5, started.handNumber());
        assertEquals(2, started.button(), "кнопка переходит к следующему месту");
    }

    @Test
    void buttonSkipsPlayersWithoutChips() {
        Table table = Table.resume(players(500, 0, 500), BLINDS, new Random(1), 0, 2);
        GameEvent.HandStarted started = (GameEvent.HandStarted) table.startHand().get(0);
        assertEquals(2, started.button(), "место 1 без фишек пропускается");
    }

    @Test
    void freshResumeBehavesLikeNewTable() {
        Table table = Table.resume(players(500, 500), BLINDS, new Random(1), -1, 0);
        assertEquals(-1, table.button());
        assertEquals(1, ((GameEvent.HandStarted) table.startHand().get(0)).handNumber());
        assertEquals(0, table.button());
    }

    @Test
    void inconsistentButtonAndHandNumberAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> Table.resume(players(500, 500), BLINDS, new Random(1), -1, 3), "раздачи были, а кнопки нет");
        assertThrows(IllegalArgumentException.class,
                () -> Table.resume(players(500, 500), BLINDS, new Random(1), 0, 0), "кнопка есть, а раздач не было");
        assertThrows(IllegalArgumentException.class,
                () -> Table.resume(players(500, 500), BLINDS, new Random(1), 2, 3), "кнопка за пределами стола");
        assertThrows(IllegalArgumentException.class,
                () -> Table.resume(players(500, 500), BLINDS, new Random(1), -2, 3));
        assertThrows(IllegalArgumentException.class,
                () -> Table.resume(players(500, 500), BLINDS, new Random(1), 0, -1));
    }

    @Test
    void sameRulesAsTheConstructorApply() {
        assertThrows(IllegalArgumentException.class,
                () -> Table.resume(players(500), BLINDS, new Random(1), -1, 0), "одного игрока мало");
    }
}
