package ru.vsu.poker.bot;

import java.util.Random;
import ru.vsu.poker.action.Action;
import ru.vsu.poker.game.PlayerView;

/**
 * Бот со случайными решениями. Использует тот же {@link Random}, что и стол, поэтому вся партия
 * определяется одним зерном.
 */
public final class RandomBot implements Bot {
    private final Random random;

    /**
     * Создаёт объект.
     *
     * @param random общий генератор случайных чисел партии
     */
    public RandomBot(Random random) {
        this.random = random;
    }

    @Override
    public Action decide(PlayerView view) {
        int roll = random.nextInt(100);
        boolean canRaise = view.canRaise();
        if (view.canCheck()) {
            if (roll < 70 || (roll < 95 && !canRaise)) {
                return new Action.Check();
            }
            return roll < 95 ? new Action.Raise(view.minRaiseTo()) : new Action.AllIn();
        }
        if (roll < 25) {
            return new Action.Fold();
        }
        if (roll < 80 || (roll < 95 && !canRaise)) {
            return new Action.Call();
        }
        return roll < 95 ? new Action.Raise(view.minRaiseTo()) : new Action.AllIn();
    }
}
