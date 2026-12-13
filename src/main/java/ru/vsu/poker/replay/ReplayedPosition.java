package ru.vsu.poker.replay;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import ru.vsu.poker.card.Card;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.Table;

/**
 * Позиция за столом, как её видно по журналу: то, что нужно, чтобы сказать «партия сыграна так же».
 * Две позиции равны, если равны все поля, поэтому живой стол и повтор из журнала сравниваются через {@code equals}.
 *
 * @param handNumber номер последней начатой раздачи (0 — ничего не начиналось)
 * @param button     место кнопки (-1, если раздач не было)
 * @param stacks     стеки по местам
 * @param board      общие карты последней раздачи
 * @param holeCards  карманные карты последней раздачи по местам (только у тех, кому они сданы)
 * @param handOver   true, если последняя раздача закончена и банки выданы
 */
public record ReplayedPosition(int handNumber, int button, List<Integer> stacks, List<Card> board,
                               Map<Integer, List<Card>> holeCards, boolean handOver) {

    public ReplayedPosition {
        stacks = List.copyOf(stacks);
        board = List.copyOf(board);
        holeCards = Map.copyOf(holeCards);
    }

    /**
     * Снимает позицию с живого стола.
     *
     * @param table стол
     * @return его позиция
     */
    public static ReplayedPosition of(Table table) {
        Map<Integer, List<Card>> hole = new TreeMap<>();
        for (Player p : table.players()) {
            if (!p.holeCards().isEmpty()) {
                hole.put(p.seat(), List.copyOf(p.holeCards()));
            }
        }
        return new ReplayedPosition(table.handNumber(), table.button(),
                table.players().stream().map(Player::stack).toList(),
                table.community(), hole, table.isHandOver());
    }
}
