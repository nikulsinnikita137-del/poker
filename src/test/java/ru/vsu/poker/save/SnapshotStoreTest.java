package ru.vsu.poker.save;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.bot.CallingStationBot;
import ru.vsu.poker.bot.RandomBot;
import ru.vsu.poker.bot.Bot;
import ru.vsu.poker.event.HandLog;
import ru.vsu.poker.game.Blinds;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.Table;
import ru.vsu.poker.json.JsonFormatException;
import ru.vsu.poker.sim.CountingRandom;
import ru.vsu.poker.sim.GameRunner;

/** Запись и чтение сохранения с диска. */
class SnapshotStoreTest {

    private static GameSnapshot sample() {
        CountingRandom random = new CountingRandom(19);
        List<Player> players = new ArrayList<>();
        List<Bot> bots = new ArrayList<>();
        for (int seat = 0; seat < 3; seat++) {
            players.add(new Player(seat, "Игрок №" + seat, 800));
            bots.add(seat == 0 ? new RandomBot(random) : new CallingStationBot());
        }
        Table table = new Table(players, new Blinds(10, 20), random);
        HandLog log = new HandLog();
        new GameRunner(table, bots, log).playHands(4);
        return GameSnapshot.capture("random", List.of(800, 800, 800), table, random, log);
    }

    private static Path tempDir() throws IOException {
        return Files.createTempDirectory("poker-save-test");
    }

    private static void cleanUp(Path dir) throws IOException {
        try (var files = Files.walk(dir)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    @Test
    void writtenSnapshotIsReadBackEqual() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("game.json");
            GameSnapshot snapshot = sample();
            SnapshotStore.write(file, snapshot);
            assertEquals(snapshot, SnapshotStore.read(file));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void fileIsReadableUtf8Json() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("game.json");
            GameSnapshot snapshot = sample();
            SnapshotStore.write(file, snapshot);
            String text = Files.readString(file, StandardCharsets.UTF_8);
            assertTrue(snapshot.handNumber() > 0, "в партии должна быть хотя бы одна раздача");
            assertTrue(text.contains("\"handNumber\" : " + snapshot.handNumber()), text);
            assertTrue(text.contains("Игрок №2"), "кириллица сохраняется как есть");
            assertTrue(text.contains("\"type\" : \"handStarted\""));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void existingFileIsReplacedAndNoTemporaryFileRemains() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("game.json");
            Files.writeString(file, "старое содержимое");
            SnapshotStore.write(file, sample());
            assertEquals(sample(), SnapshotStore.read(file));
            try (var names = Files.list(dir)) {
                assertEquals(List.of("game.json"), names.map(p -> p.getFileName().toString()).toList());
            }
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void missingFileGivesReadableError() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("nothing.json");
            UncheckedIOException e = assertThrows(UncheckedIOException.class, () -> SnapshotStore.read(file));
            assertTrue(e.getMessage().contains("nothing.json"), e.getMessage());
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void garbageFileIsRejected() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("game.json");
            Files.writeString(file, "это не json");
            assertThrows(JsonFormatException.class, () -> SnapshotStore.read(file));
            Files.writeString(file, "");
            assertThrows(JsonFormatException.class, () -> SnapshotStore.read(file));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void editedFileThatContradictsItsJournalIsRejected() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("game.json");
            GameSnapshot snapshot = sample();
            SnapshotStore.write(file, snapshot);
            int stack = snapshot.players().get(0).stack();
            String text = Files.readString(file, StandardCharsets.UTF_8)
                    .replaceFirst("\"stack\" : " + stack, "\"stack\" : " + (stack + 500));
            Files.writeString(file, text, StandardCharsets.UTF_8);
            assertThrows(JsonFormatException.class, () -> SnapshotStore.read(file));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void writingToMissingDirectoryFailsCleanly() throws IOException {
        Path dir = tempDir();
        try {
            Path file = dir.resolve("no-such-dir").resolve("game.json");
            assertThrows(UncheckedIOException.class, () -> SnapshotStore.write(file, sample()));
            assertFalse(Files.exists(dir.resolve("no-such-dir")));
        } finally {
            cleanUp(dir);
        }
    }

    @Test
    void writingOverADirectoryFails() throws IOException {
        Path dir = tempDir();
        try {
            Path target = Files.createDirectory(dir.resolve("saves"));
            Files.writeString(target.resolve("keep.txt"), "x");
            assertThrows(UncheckedIOException.class, () -> SnapshotStore.write(target, sample()));
            assertTrue(Files.exists(target.resolve("keep.txt")), "чужие файлы не тронуты");
            try (var names = Files.list(dir)) {
                assertEquals(List.of("saves"), names.map(p -> p.getFileName().toString()).toList(),
                        "временный файл не должен остаться");
            }
        } finally {
            cleanUp(dir);
        }
    }
}
