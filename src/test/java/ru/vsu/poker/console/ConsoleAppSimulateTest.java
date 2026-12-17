package ru.vsu.poker.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Ключ {@code --simulate}: статистика по раздачам вместо журнала партии. */
class ConsoleAppSimulateTest {

    private record Result(int code, String output) {
    }

    private static Result run(String... args) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int code = ConsoleApp.run(args, new ByteArrayInputStream(new byte[0]),
                new PrintStream(buffer, true, StandardCharsets.UTF_8));
        return new Result(code, buffer.toString(StandardCharsets.UTF_8));
    }

    @Test
    void printsStatisticsForEveryStrategy() {
        Result r = run("--simulate", "200", "--bots", "threshold", "--players", "4", "--seed", "1");

        assertEquals(0, r.code);
        assertTrue(r.output.contains("Симуляция: 200 раздач"));
        assertTrue(r.output.contains("Средний банк"));
        assertTrue(r.output.contains("Вскрытие карт"));
        for (String name : new String[]{"Осторожный", "Свободный", "Агрессивный", "Колл-станция"}) {
            assertTrue(r.output.contains(name), name);
        }
        assertFalse(r.output.contains("Раздача №"), "журнал раздач в симуляции не печатается");
    }

    @Test
    void sameSeedGivesTheSameOutput() {
        assertEquals(run("--simulate", "100", "--seed", "5").output, run("--simulate", "100", "--seed", "5").output);
    }

    @Test
    void repeatedStrategiesAreNumbered() {
        Result r = run("--simulate", "50", "--bots", "random", "--players", "5");

        assertTrue(r.output.contains("Случайный 3"));
        assertTrue(r.output.contains("Колл-станция 2"));
    }

    @Test
    void conflictingKeysAreRefused() {
        for (String key : new String[]{"--hands", "--save", "--load"}) {
            Result r = run("--simulate", "10", key, "3");
            assertEquals(2, r.code, key);
            assertTrue(r.output.contains("нельзя указывать вместе с --simulate"), key);
        }
        assertEquals(2, run("--simulate", "10", "--human").code);
    }

    @Test
    void badCountIsRefused() {
        assertEquals(2, run("--simulate", "0").code);
        assertEquals(2, run("--simulate", "abc").code);
        assertEquals(2, run("--simulate").code);
    }

    @Test
    void formatterUsesDotAsDecimalSeparator() {
        Result r = run("--simulate", "20", "--seed", "3");
        assertTrue(r.output.matches("(?s).*Средний банк: \\d+\\.\\d.*"), r.output);
    }

    @Test
    void parallelKeyGivesTheSameStatisticsAsSequentialRun() {
        Result sequential = run("--simulate", "300", "--bots", "threshold", "--seed", "4");
        Result parallel = run("--simulate", "300", "--bots", "threshold", "--seed", "4", "--parallel");

        assertEquals(0, parallel.code);
        assertEquals(sequential.output, parallel.output);
    }

    @Test
    void parallelWithoutSimulateIsRefused() {
        Result r = run("--parallel");
        assertEquals(2, r.code);
        assertTrue(r.output.contains("--parallel работает только вместе с --simulate"));
    }
}
