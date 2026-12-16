package ru.vsu.poker.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Генератор с восстановимым состоянием: те же числа, что у обычного Random, и точное продолжение. */
class CountingRandomTest {

    /** Разные методы Random подряд: восстановление не должно зависеть от того, какими пользовались. */
    private static List<Object> mixedDraws(Random random, int rounds) {
        List<Object> result = new ArrayList<>();
        for (int i = 0; i < rounds; i++) {
            result.add(random.nextInt(52));
            result.add(random.nextInt());
            result.add(random.nextLong());
            result.add(random.nextBoolean());
            result.add(random.nextDouble());
            result.add(random.nextInt(1_000_003));
        }
        return result;
    }

    @Test
    void givesTheSameNumbersAsPlainRandom() {
        assertEquals(mixedDraws(new Random(5), 50), mixedDraws(new CountingRandom(5), 50));
    }

    @Test
    void countsEveryStep() {
        CountingRandom random = new CountingRandom(1);
        assertEquals(0, random.draws());
        for (int i = 1; i <= 10; i++) {
            random.nextInt();
            assertEquals(i, random.draws());
        }
        random.nextLong();   // два шага по 32 бита
        assertEquals(12, random.draws());
    }

    @Test
    void remembersItsSeed() {
        assertEquals(-77, new CountingRandom(-77).seed());
        assertEquals(-77, new CountingRandom(-77, 5).seed());
    }

    @Test
    void restoredGeneratorContinuesExactlyLikeTheOriginal() {
        CountingRandom original = new CountingRandom(42);
        mixedDraws(original, 17);
        CountingRandom restored = new CountingRandom(original.seed(), original.draws());
        assertEquals(original.draws(), restored.draws());
        assertEquals(mixedDraws(original, 100), mixedDraws(restored, 100));
    }

    @Test
    void restoreWorksAtAnyPoint() {
        for (int steps : new int[] {0, 1, 2, 31, 32, 33, 1000}) {
            CountingRandom original = new CountingRandom(9);
            for (int i = 0; i < steps; i++) {
                original.nextInt(7);
            }
            CountingRandom restored = new CountingRandom(9, original.draws());
            assertEquals(mixedDraws(original, 5), mixedDraws(restored, 5), "после " + steps + " вызовов");
        }
    }

    @Test
    void restoredGeneratorShufflesTheSameWay() {
        CountingRandom original = new CountingRandom(3);
        List<Integer> warmUp = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9));
        Collections.shuffle(warmUp, original);
        CountingRandom restored = new CountingRandom(3, original.draws());
        List<Integer> a = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12));
        List<Integer> b = new ArrayList<>(a);
        Collections.shuffle(a, original);
        Collections.shuffle(b, restored);
        assertEquals(a, b);
    }

    @Test
    void zeroStepsIsAFreshGenerator() {
        assertEquals(mixedDraws(new CountingRandom(8), 10), mixedDraws(new CountingRandom(8, 0), 10));
    }

    @Test
    void negativeStepCountIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new CountingRandom(1, -1));
    }
}
