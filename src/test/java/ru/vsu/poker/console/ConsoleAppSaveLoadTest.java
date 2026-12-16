package ru.vsu.poker.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Ключи {@code --save} и {@code --load}: сохранить партию и продолжить её в другом запуске. */
class ConsoleAppSaveLoadTest {

    private record Result(int code, String output) {
    }

    private static Result run(String input, String... args) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int code = ConsoleApp.run(args, new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(buffer, true, StandardCharsets.UTF_8));
        return new Result(code, buffer.toString(StandardCharsets.UTF_8));
    }

    private static Path tempDir() throws IOException {
        return Files.createTempDirectory("poker-console-test");
    }

    private static void cleanUp(Path dir) throws IOException {
        try (var files = Files.walk(dir)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    /** Журнал раздач начиная с раздачи №from и итоговые стеки: то, что должно совпасть у обычной и прерванной игры. */
    private static String tail(String output, int from) {
        int start = output.indexOf("=== Раздача №" + from);
        int end = output.indexOf("Итоги после");
        String log = output.substring(start, end);
        String standings = output.substring(output.indexOf('\n', end) + 1);
        return log + standings;
    }

    @Test
    void savedGameIsContinuedExactlyLikeAnUninterruptedOne() throws IOException {
        Path dir = tempDir();
        try {
            String file = dir.resolve("game.json").toString();
            String straight = run("", "--seed", "7", "--hands", "5").output();
            Result first = run("", "--seed", "7", "--hands", "3", "--save", file);
            Result second = run("", "--load", file, "--hands", "2");
            assertEquals(0, first.code());
            assertEquals(0, second.code());
            assertEquals(tail(straight, 4), tail(second.output(), 4));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void thresholdBotsAreRememberedInTheFile() throws IOException {
        Path dir = tempDir();
        try {
            String file = dir.resolve("game.json").toString();
            String straight = run("", "--bots", "threshold", "--seed", "5", "--hands", "8").output();
            run("", "--bots", "threshold", "--seed", "5", "--hands", "4", "--save", file);
            Result resumed = run("", "--load", file, "--hands", "4");
            assertEquals(0, resumed.code());
            assertEquals(tail(straight, 5), tail(resumed.output(), 5));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void saveReportsAndWritesAFileWithTheState() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("game.json");
            Result r = run("", "--seed", "1", "--hands", "3", "--save", file.toString());
            assertEquals(0, r.code());
            assertTrue(r.output().contains("Партия сохранена в файл"), r.output());
            assertTrue(r.output().contains("сыграно раздач: 3"));
            String text = Files.readString(file, StandardCharsets.UTF_8);
            assertTrue(text.contains("\"handNumber\" : 3"));
            assertTrue(text.contains("\"seed\" : 1"));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void loadAnnouncesTheContinuation() throws IOException {
        Path dir = tempDir();
        try {
            String file = dir.resolve("game.json").toString();
            run("", "--seed", "7", "--hands", "2", "--save", file);
            Result r = run("", "--load", file, "--hands", "1");
            assertTrue(r.output().contains("Продолжение партии из файла"), r.output());
            assertTrue(r.output().contains("сыграно раздач: 2"));
            assertTrue(r.output().contains("=== Раздача №3"));
            assertFalse(r.output().contains("=== Раздача №1"), "старые раздачи заново не печатаются");
            assertTrue(r.output().contains("Итоги после 1 раздач"));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void finishedGameCanBeSavedAndLoadedWithoutNewHands() throws IOException {
        Path dir = tempDir();
        try {
            String file = dir.resolve("game.json").toString();
            // При зерне 2 уже в первой раздаче все идут ва-банк, и остаётся один игрок с фишками
            Result first = run("", "--seed", "2", "--hands", "5", "--save", file);
            assertEquals(0, first.code());
            assertTrue(first.output().contains("Игра закончилась раньше"));
            Result again = run("", "--load", file, "--hands", "3");
            assertEquals(0, again.code());
            assertTrue(again.output().contains("Итоги после 0 раздач"), again.output());
            assertTrue(again.output().contains("Игра закончилась раньше"));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void gameCanBeSavedLoadedAndSavedAgain() throws IOException {
        Path dir = tempDir();
        try {
            String first = dir.resolve("a.json").toString();
            String second = dir.resolve("b.json").toString();
            run("", "--seed", "9", "--hands", "2", "--save", first);
            Result middle = run("", "--load", first, "--hands", "2", "--save", second);
            assertEquals(0, middle.code());
            Result last = run("", "--load", second, "--hands", "1");
            String straight = run("", "--seed", "9", "--hands", "5").output();
            assertEquals(tail(straight, 5), tail(last.output(), 5));
            assertTrue(Files.readString(Path.of(second), StandardCharsets.UTF_8).contains("\"handNumber\" : 4"));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void loadAndSaveMayUseTheSameFile() throws IOException {
        Path dir = tempDir();
        try {
            String file = dir.resolve("game.json").toString();
            run("", "--seed", "3", "--hands", "2", "--save", file);
            Result r = run("", "--load", file, "--hands", "2", "--save", file);
            assertEquals(0, r.code());
            assertTrue(Files.readString(Path.of(file), StandardCharsets.UTF_8).contains("\"handNumber\" : 4"));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void humanCanContinueASavedGame() throws IOException {
        Path dir = tempDir();
        try {
            String file = dir.resolve("game.json").toString();
            run("", "--seed", "3", "--hands", "2", "--save", file);
            Result r = run("fold\nfold\nfold\nfold\nfold\nfold\n", "--load", file, "--human", "--hands", "1");
            assertTrue(r.output().contains("Продолжение партии"), r.output());
            assertTrue(r.output().contains("=== Раздача №3"));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void missingFileGivesErrorCodeThree() throws IOException {
        Path dir = tempDir();
        try {
            Result r = run("", "--load", dir.resolve("nothing.json").toString());
            assertEquals(3, r.code());
            assertTrue(r.output().contains("Ошибка:"), r.output());
            assertTrue(r.output().contains("nothing.json"));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void brokenFileGivesErrorCodeThree() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("game.json");
            Files.writeString(file, "{ не json");
            Result r = run("", "--load", file.toString());
            assertEquals(3, r.code());
            assertTrue(r.output().contains("Ошибка:"));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void editedFileIsNotAccepted() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("game.json");
            run("", "--seed", "4", "--hands", "2", "--save", file.toString());
            String text = Files.readString(file, StandardCharsets.UTF_8);
            // Приписываем первому игроку лишние фишки: журнал этого не подтверждает
            Files.writeString(file, text.replaceFirst("\"stack\" : (\\d+)", "\"stack\" : 99999"),
                    StandardCharsets.UTF_8);
            Result r = run("", "--load", file.toString(), "--hands", "1");
            assertEquals(3, r.code());
            assertTrue(r.output().contains("Журнал не сходится"), r.output());
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void unwritableSavePathGivesErrorCodeThree() throws IOException {
        Path dir = tempDir();
        try {
            Result r = run("", "--hands", "1", "--save", dir.resolve("no-dir").resolve("game.json").toString());
            assertEquals(3, r.code());
            assertTrue(r.output().contains("Ошибка:"));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void interruptedHumanGameIsNotSaved() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("game.json");
            Result r = run("", "--human", "--players", "2", "--hands", "1", "--save", file.toString());
            assertEquals(1, r.code());
            assertFalse(Files.exists(file), "посреди раздачи сохранять нельзя");
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void optionsThatComeFromTheFileCannotBeGivenWithLoad() {
        for (String[] args : new String[][] {
                {"--load", "x.json", "--seed", "1"}, {"--load", "x.json", "--players", "3"},
                {"--load", "x.json", "--stack", "500"}, {"--load", "x.json", "--bots", "threshold"}}) {
            Result r = run("", args);
            assertEquals(2, r.code(), String.join(" ", args));
            assertTrue(r.output().contains("нельзя указывать вместе с --load"), r.output());
        }
    }

    @Test
    void saveAndLoadNeedAFileName() {
        for (String[] args : new String[][] {{"--save"}, {"--load"}}) {
            Result r = run("", args);
            assertEquals(2, r.code());
            assertTrue(r.output().contains("нужно имя файла"));
        }
    }

    @Test
    void usageMentionsSaveAndLoad() {
        String usage = run("", "--help").output();
        assertTrue(usage.contains("--save"));
        assertTrue(usage.contains("--load"));
    }

    @Test
    void plainRunStillPrintsTheSameAsBefore() {
        assertEquals(run("", "--seed", "7", "--hands", "3").output(), run("", "--seed", "7", "--hands", "3").output());
        assertNotEquals(run("", "--seed", "7", "--hands", "3").output(), run("", "--seed", "8", "--hands", "3").output());
    }
}
