package ru.vsu.poker.game;

import java.util.List;
import ru.vsu.poker.card.Card;

/**
 * Что игрок видит за столом в свой ход: свои карты, общие карты, ставки и стеки. Закрытых карт
 * соперников здесь нет и добраться до них нельзя: в записи нет ни {@link Player}, ни {@link Table}.
 * Бот получает только такой снимок, поэтому подсмотреть чужие карты он не может, даже если захочет.
 *
 * <p>Снимок неизменяемый: после хода он не обновляется, для следующего хода делается новый.
 *
 * @param seat        место игрока
 * @param name        имя игрока
 * @param position    позиция относительно кнопки
 * @param holeCards   карманные карты игрока
 * @param board       общие карты на столе (0, 3, 4 или 5)
 * @param phaseName   название круга торговли («Префлоп», «Флоп», …)
 * @param stack       фишки игрока, не внесённые в банк
 * @param roundBet    сколько игрок уже внёс в этом круге
 * @param contributed сколько игрок уже внёс за всю раздачу
 * @param currentBet  ставка круга, которую нужно уравнять
 * @param amountToCall сколько игроку нужно доплатить, чтобы уравнять (0 — можно сделать check)
 * @param minRaiseTo  минимальный размер ставки, до которого можно повысить («raise to»)
 * @param pot         сумма вкладов всех игроков в раздаче
 * @param bigBlind    размер большого блайнда
 * @param opponents   соперники по раздаче в порядке хода, начиная со следующего за игроком
 */
public record PlayerView(int seat, String name, Position position, List<Card> holeCards, List<Card> board,
                         String phaseName, int stack, int roundBet, int contributed, int currentBet,
                         int amountToCall, int minRaiseTo, int pot, int bigBlind, List<Opponent> opponents) {

    public PlayerView {
        holeCards = List.copyOf(holeCards);
        board = List.copyOf(board);
        opponents = List.copyOf(opponents);
    }

    /**
     * Соперник: только то, что видно всем за столом. Карманных карт здесь нет.
     *
     * @param seat        место
     * @param name        имя
     * @param position    позиция относительно кнопки
     * @param stack       фишки, не внесённые в банк
     * @param roundBet    сколько внёс в этом круге
     * @param contributed сколько внёс за раздачу
     * @param folded      true, если сбросил карты
     * @param allIn       true, если поставил все фишки
     */
    public record Opponent(int seat, String name, Position position, int stack, int roundBet, int contributed,
                           boolean folded, boolean allIn) {
    }

    /**
     * Проверяет условие: уравнивать нечего и можно сделать check.
     *
     * @return true, если уравнивать нечего и можно сделать check
     */
    public boolean canCheck() {
        return amountToCall == 0;
    }

    /**
     * Проверяет условие: фишек хватает хотя бы на минимальное повышение (правило короткого all-in не учитывается).
     *
     * @return true, если фишек хватает хотя бы на минимальное повышение (правило короткого all-in не учитывается)
     */
    public boolean canRaise() {
        return minRaiseTo - roundBet <= stack;
    }

    /**
     * Сколько соперников ещё не сбросили карты.
     *
     * @return сколько соперников ещё не сбросили карты
     */
    public int opponentsInGame() {
        return (int) opponents.stream().filter(o -> !o.folded()).count();
    }
}
