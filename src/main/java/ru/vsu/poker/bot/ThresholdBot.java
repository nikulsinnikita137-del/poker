package ru.vsu.poker.bot;

import ru.vsu.poker.action.Action;
import ru.vsu.poker.game.PlayerView;

/**
 * Бот с порогом входа в банк. Оценивает руку числом от 0 до 1 ({@link HandStrength}) и решает так:
 * <ul>
 *   <li>рука слабее порога входа: сбросить карты, если нужно доплатить, и пропустить ход, если можно бесплатно;</li>
 *   <li>рука не слабее порога входа: уравнять или пропустить ход;</li>
 *   <li>рука не слабее порога повышения и фишек хватает: повысить ставку на половину банка.</li>
 * </ul>
 * Решает только по {@link PlayerView} и ничего случайного не использует: одно и то же положение даёт
 * одно и то же действие, поэтому партии воспроизводятся по зерну колоды.
 *
 * <p>Бот помнит одно: если повышение отклонили (например, после короткого all-in соперника), следующий ход
 * он сделает без повышения. Поэтому у каждого стола должен быть свой экземпляр бота.
 */
public final class ThresholdBot implements Bot {
    private final double entryThreshold;
    private final double raiseThreshold;
    private boolean raiseRejected;

    /**
     * Создаёт объект.
     *
     * @param entryThreshold порог входа в банк, от 0 до 1: с более слабой рукой бот не платит
     * @param raiseThreshold порог повышения: не меньше порога входа (значение больше 1 — бот не повышает никогда)
     * @throws IllegalArgumentException если пороги вне допустимых границ
     */
    public ThresholdBot(double entryThreshold, double raiseThreshold) {
        if (!(entryThreshold >= 0 && entryThreshold <= 1)) {
            throw new IllegalArgumentException("Порог входа должен быть от 0 до 1: " + entryThreshold);
        }
        if (!(raiseThreshold >= entryThreshold)) {
            throw new IllegalArgumentException("Порог повышения (" + raiseThreshold
                    + ") не может быть ниже порога входа (" + entryThreshold + ")");
        }
        this.entryThreshold = entryThreshold;
        this.raiseThreshold = raiseThreshold;
    }

    /**
     * Осторожный бот: входит в банк только с хорошей рукой, повышает редко.
     *
     * @return осторожный бот: входит в банк только с хорошей рукой, повышает редко
     */
    public static ThresholdBot tight() {
        return new ThresholdBot(0.40, 0.65);
    }

    /**
     * Бот, который входит в банк почти с любой рукой, а повышает только с сильной.
     *
     * @return бот, который входит в банк почти с любой рукой, а повышает только с сильной
     */
    public static ThresholdBot loose() {
        return new ThresholdBot(0.15, 0.70);
    }

    /**
     * Бот средней разборчивости, который повышает уже с рукой выше среднего.
     *
     * @return бот средней разборчивости, который повышает уже с рукой выше среднего
     */
    public static ThresholdBot aggressive() {
        return new ThresholdBot(0.25, 0.45);
    }

    /**
     * Порог входа в банк.
     *
     * @return порог входа в банк
     */
    public double entryThreshold() {
        return entryThreshold;
    }

    /**
     * Порог повышения.
     *
     * @return порог повышения
     */
    public double raiseThreshold() {
        return raiseThreshold;
    }

    @Override
    public Action decide(PlayerView view) {
        boolean mayRaise = !raiseRejected;
        raiseRejected = false;
        double strength = HandStrength.of(view.holeCards(), view.board());
        if (strength < entryThreshold) {
            return view.canCheck() ? new Action.Check() : new Action.Fold();
        }
        if (strength >= raiseThreshold && mayRaise && view.canRaise()) {
            return new Action.Raise(raiseTo(view));
        }
        return view.canCheck() ? new Action.Check() : new Action.Call();
    }

    /** Повышение на половину банка, но не меньше минимального и не больше, чем есть фишек. */
    private static int raiseTo(PlayerView view) {
        int target = Math.max(view.minRaiseTo(), view.currentBet() + view.pot() / 2);
        return Math.min(target, view.roundBet() + view.stack());
    }

    @Override
    public void rejected(String reason) {
        raiseRejected = true;
    }
}
