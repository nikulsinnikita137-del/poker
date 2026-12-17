package ru.vsu.poker.sim;

import java.util.Random;

/**
 * Генератор случайных чисел, состояние которого можно сохранить и восстановить.
 *
 * <p>У обычного {@link Random} внутреннее состояние наружу не отдаётся. Но оно целиком определяется зерном
 * и числом сделанных шагов, поэтому здесь считаются шаги: {@code new CountingRandom(seed, draws)} продвигает
 * свежий генератор на столько же шагов и выдаёт дальше те же числа, что и исходный. Последовательность
 * чисел полностью совпадает с {@code new Random(seed)}, поэтому партии с тем же зерном не меняются.
 *
 * <p>Класс рассчитан на один поток: счётчик шагов не синхронизирован.
 */
public final class CountingRandom extends Random {
    private final long seed;
    private long draws;

    /**
     * Создаёт генератор с нуля.
     *
     * @param seed зерно
     */
    public CountingRandom(long seed) {
        this(seed, 0);
    }

    /**
     * Восстанавливает генератор: зерно плюс число шагов, уже сделанных исходным.
     *
     * @param seed  зерно
     * @param draws сколько шагов уже сделано (не меньше нуля)
     * @throws IllegalArgumentException если число шагов отрицательно
     */
    public CountingRandom(long seed, long draws) {
        super(seed);
        if (draws < 0) {
            throw new IllegalArgumentException("Число шагов генератора не может быть отрицательным: " + draws);
        }
        this.seed = seed;
        // Состояние после N шагов не зависит от того, сколько бит запрошено на каждом шаге
        for (long i = 0; i < draws; i++) {
            next(32);
        }
    }

    /** Любой метод {@link Random} получает случайные биты через этот метод, поэтому шаги считаются здесь. */
    @Override
    protected int next(int bits) {
        draws++;
        return super.next(bits);
    }

    /**
     * Зерно, с которого начат генератор.
     *
     * @return зерно, с которого начат генератор
     */
    public long seed() {
        return seed;
    }

    /**
     * Сколько шагов генератор уже сделал.
     *
     * @return сколько шагов генератор уже сделал
     */
    public long draws() {
        return draws;
    }
}
