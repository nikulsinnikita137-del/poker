package ru.vsu.poker.sim;

import java.util.Objects;
import java.util.Random;
import java.util.function.Function;
import ru.vsu.poker.bot.Bot;

/**
 * Стратегия для симуляции: название и способ создать бота. Бота создают заново на каждую раздачу и передают
 * ему генератор этой раздачи: у ботов бывает состояние, а общий бот на все раздачи сделал бы их зависимыми
 * (и сломал бы параллельный запуск).
 *
 * @param name    название в отчёте (не пустое; у стратегий одной симуляции названия разные)
 * @param factory создаёт бота по генератору раздачи
 */
public record Strategy(String name, Function<Random, Bot> factory) {

    public Strategy {
        Objects.requireNonNull(factory, "factory");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("У стратегии должно быть название");
        }
    }
}
