package ru.vsu.poker.json;

/** Ошибка чтения или записи JSON: текст не разбирается или описывает недопустимое значение. */
public final class JsonFormatException extends RuntimeException {

    /**
     * Создаёт объект.
     *
     * @param message описание проблемы
     * @param cause   исходная ошибка Jackson
     */
    public JsonFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
