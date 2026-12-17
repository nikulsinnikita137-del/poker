package ru.vsu.poker.bot;

import ru.vsu.poker.action.Action;
import ru.vsu.poker.game.PlayerView;

/** Тот, кто принимает решения за игрока: встроенный бот или человек за консолью. */
public interface Bot {

    /**
     * Выбирает действие. Бот видит только то, что видит игрок: свои карты, общие карты, ставки и стеки.
     *
     * @param view снимок стола глазами игрока, за которого нужно сходить
     * @return выбранное действие
     */
    Action decide(PlayerView view);

    /**
     * Сообщает, что выбранное действие нарушило правила. Человек может прочитать причину и походить заново.
     *
     * @param reason причина отказа
     */
    default void rejected(String reason) {
    }

    /**
     * Проверяет условие: за ботом сидит человек: ему можно ошибаться сколько угодно раз.
     *
     * @return true, если за ботом сидит человек: ему можно ошибаться сколько угодно раз
     */
    default boolean isInteractive() {
        return false;
    }
}
