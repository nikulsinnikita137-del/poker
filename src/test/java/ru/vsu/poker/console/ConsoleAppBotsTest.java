package ru.vsu.poker.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Ключ {@code --bots}: выбор набора ботов в консольном приложении. */
class ConsoleAppBotsTest {

    private record Result(int code, String output) {
    }

    private static Result run(String... args) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int code = ConsoleApp.run(args, new ByteArrayInputStream(new byte[0]),
                new PrintStream(buffer, true, StandardCharsets.UTF_8));
        return new Result(code, buffer.toString(StandardCharsets.UTF_8));
    }

    @Test
    void thresholdBotsPlayAFullGame() {
        Result r = run("--bots", "threshold", "--seed", "5", "--hands", "20");
        assertEquals(0, r.code());
        assertTrue(r.output().contains("=== Раздача №1"));
        assertTrue(r.output().contains("Итоги после 20 раздач"));
    }

    @Test
    void thresholdGameIsReproducibleBySeed() {
        assertEquals(run("--bots", "threshold", "--seed", "9", "--hands", "10").output(),
                run("--bots", "threshold", "--seed", "9", "--hands", "10").output());
    }

    @Test
    void randomIsTheDefaultAndKeepsTheOldGames() {
        assertEquals(run("--seed", "7", "--hands", "5").output(),
                run("--bots", "random", "--seed", "7", "--hands", "5").output());
    }

    @Test
    void thresholdAndRandomBotsPlayDifferently() {
        assertNotEquals(run("--bots", "threshold", "--seed", "7", "--hands", "5").output(),
                run("--bots", "random", "--seed", "7", "--hands", "5").output());
    }

    @Test
    void badBotKindIsRejectedWithUsage() {
        for (String[] args : new String[][] {{"--bots", "genius"}, {"--bots"}}) {
            Result r = run(args);
            assertEquals(2, r.code(), String.join(" ", args));
            assertTrue(r.output().contains("Ошибка:"));
            assertTrue(r.output().contains("--bots"));
        }
    }

    @Test
    void usageMentionsTheNewKey() {
        assertTrue(run("--help").output().contains("--bots"));
    }

    @Test
    void humanCanPlayAgainstThresholdBots() {
        Result r = run("--bots", "threshold", "--human", "--players", "2", "--hands", "1", "--seed", "3");
        assertEquals(1, r.code(), "ввода нет, поэтому игра останавливается на ходе человека");
        assertTrue(r.output().contains("Ваш ход"));
    }
}
