package ru.vsu.poker.save;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import ru.vsu.poker.json.PokerJson;

/** Чтение и запись снимка партии в файл JSON. */
public final class SnapshotStore {

    private SnapshotStore() {
    }

    /**
     * Записывает снимок в файл. Сначала пишется временный файл рядом, потом он переименовывается:
     * так прерванная запись не оставит наполовину записанного сохранения.
     *
     * @param file     куда писать (перезаписывается)
     * @param snapshot снимок
     * @throws UncheckedIOException если файл записать не удалось
     */
    public static void write(Path file, GameSnapshot snapshot) {
        String text = PokerJson.toPrettyJson(snapshot);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.writeString(temp, text, StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // временный файл не удалился: основная ошибка важнее
            }
            throw new UncheckedIOException("Не удалось записать файл " + file + ": " + e, e);
        }
    }

    /**
     * Читает снимок из файла и проверяет его (журнал должен сходиться с состоянием).
     *
     * @param file файл сохранения
     * @return снимок
     * @throws UncheckedIOException     если файл прочитать не удалось
     * @throws ru.vsu.poker.json.JsonFormatException если файл не разбирается или не проходит проверку
     */
    public static GameSnapshot read(Path file) {
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось прочитать файл " + file + ": " + e, e);
        }
        return PokerJson.fromJson(text, GameSnapshot.class);
    }
}
