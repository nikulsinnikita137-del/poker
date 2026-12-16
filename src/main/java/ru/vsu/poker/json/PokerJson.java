package ru.vsu.poker.json;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.deser.std.FromStringDeserializer;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import ru.vsu.poker.action.Action;
import ru.vsu.poker.card.Card;
import ru.vsu.poker.event.GameEvent;

/**
 * Чтение и запись модели игры в JSON: карты, действия и события.
 *
 * <p>Карта пишется строкой («As», «Td»), действие и событие — объектом с полем {@code type}.
 * Все ошибки формата сообщаются одним непроверяемым исключением {@link JsonFormatException}.
 */
public final class PokerJson {
    private static final ObjectMapper MAPPER = createMapper();

    private PokerJson() {
    }

    private static ObjectMapper createMapper() {
        SimpleModule cards = new SimpleModule("poker-cards");
        cards.addSerializer(Card.class, new StdSerializer<>(Card.class) {
            @Override
            public void serialize(Card card, JsonGenerator gen, SerializerProvider provider) throws IOException {
                gen.writeString(card.toString());
            }
        });
        cards.addDeserializer(Card.class, new FromStringDeserializer<>(Card.class) {
            @Override
            protected Card _deserialize(String value, DeserializationContext ctxt) {
                return Card.parse(value);
            }
        });
        return new ObjectMapper()
                .registerModule(cards)
                .addMixIn(Action.class, JsonMixins.ActionMixin.class)
                .addMixIn(GameEvent.class, JsonMixins.GameEventMixin.class)
                // check, fold, call и all-in не имеют полей: без этого Jackson откажется их писать
                .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
                .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    /**
     * Записывает карту, действие, событие или любой другой объект модели.
     *
     * @param value значение
     * @return JSON одной строкой
     * @throws JsonFormatException если значение записать нельзя
     */
    public static String toJson(Object value) {
        Objects.requireNonNull(value, "value");
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new JsonFormatException("Не удалось записать JSON: " + e.getOriginalMessage(), e);
        }
    }

    /**
     * Записывает любой объект модели в JSON с отступами (для файлов, которые читает человек).
     *
     * @param value значение
     * @return JSON с отступами
     * @throws JsonFormatException если значение записать нельзя
     */
    public static String toPrettyJson(Object value) {
        Objects.requireNonNull(value, "value");
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new JsonFormatException("Не удалось записать JSON: " + e.getOriginalMessage(), e);
        }
    }

    /**
     * Читает объект заданного типа (запись из пакета модели или сохранения).
     *
     * @param json текст
     * @param type тип результата
     * @param <T>  тип результата
     * @return прочитанное значение
     * @throws JsonFormatException если текст не разбирается, в нём лишние поля или значение недопустимо
     */
    public static <T> T fromJson(String json, Class<T> type) {
        return read(json, MAPPER.constructType(type));
    }

    /**
     * Записывает список событий (журнал) в JSON с отступами, чтобы файл можно было читать глазами.
     *
     * @param events события по порядку
     * @return JSON-массив
     * @throws JsonFormatException если события записать нельзя
     */
    public static String eventsToJson(List<GameEvent> events) {
        Objects.requireNonNull(events, "events");
        try {
            // Тип списка указан явно: иначе из-за стирания типов Jackson не запишет поле type у элементов
            return MAPPER.writerFor(new TypeReference<List<GameEvent>>() { })
                    .withDefaultPrettyPrinter()
                    .writeValueAsString(events);
        } catch (JsonProcessingException e) {
            throw new JsonFormatException("Не удалось записать журнал: " + e.getOriginalMessage(), e);
        }
    }

    /**
     * Читает карту из JSON-строки вида {@code "As"}.
     *
     * @param json текст
     * @return карта
     * @throws JsonFormatException если текст не разбирается
     */
    public static Card cardFromJson(String json) {
        return read(json, new TypeReference<Card>() { });
    }

    /**
     * Читает действие из JSON.
     *
     * @param json текст вида {@code {"type":"raise","to":40}}
     * @return действие
     * @throws JsonFormatException если текст не разбирается или действие недопустимо
     */
    public static Action actionFromJson(String json) {
        return read(json, new TypeReference<Action>() { });
    }

    /**
     * Читает одно событие из JSON.
     *
     * @param json текст
     * @return событие
     * @throws JsonFormatException если текст не разбирается
     */
    public static GameEvent eventFromJson(String json) {
        return read(json, new TypeReference<GameEvent>() { });
    }

    /**
     * Читает журнал: JSON-массив событий.
     *
     * @param json текст
     * @return события по порядку (список неизменяемый)
     * @throws JsonFormatException если текст не разбирается
     */
    public static List<GameEvent> eventsFromJson(String json) {
        return List.copyOf(read(json, new TypeReference<List<GameEvent>>() { }));
    }

    private static <T> T read(String json, TypeReference<T> type) {
        return read(json, MAPPER.constructType(type));
    }

    private static <T> T read(String json, com.fasterxml.jackson.databind.JavaType type) {
        Objects.requireNonNull(json, "json");
        try {
            T value = MAPPER.readValue(json, type);
            if (value == null) {
                throw new JsonFormatException("Ожидалось значение, а не null", null);
            }
            return value;
        } catch (JsonProcessingException e) {
            throw new JsonFormatException("Некорректный JSON: " + e.getOriginalMessage(), e);
        }
    }
}
