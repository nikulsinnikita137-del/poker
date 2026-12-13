package ru.vsu.poker.json;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import ru.vsu.poker.action.Action;
import ru.vsu.poker.event.GameEvent;

/**
 * Подсказки Jackson для модели игры. Они вынесены в «примеси» (mix-in), чтобы классы механики
 * ничего не знали о JSON: правила остаются отдельно от формата хранения.
 */
final class JsonMixins {

    private JsonMixins() {
    }

    /** Действие записывается с полем {@code type}: {@code {"type":"raise","to":40}}. */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
    @JsonSubTypes({
            @JsonSubTypes.Type(value = Action.Fold.class, name = "fold"),
            @JsonSubTypes.Type(value = Action.Check.class, name = "check"),
            @JsonSubTypes.Type(value = Action.Call.class, name = "call"),
            @JsonSubTypes.Type(value = Action.Raise.class, name = "raise"),
            @JsonSubTypes.Type(value = Action.AllIn.class, name = "allIn")
    })
    interface ActionMixin {
    }

    /** Событие записывается с полем {@code type}: {@code {"type":"handStarted","handNumber":1,...}}. */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
    @JsonSubTypes({
            @JsonSubTypes.Type(value = GameEvent.HandStarted.class, name = "handStarted"),
            @JsonSubTypes.Type(value = GameEvent.BlindPosted.class, name = "blindPosted"),
            @JsonSubTypes.Type(value = GameEvent.HoleCardsDealt.class, name = "holeCardsDealt"),
            @JsonSubTypes.Type(value = GameEvent.PlayerActed.class, name = "playerActed"),
            @JsonSubTypes.Type(value = GameEvent.BoardDealt.class, name = "boardDealt"),
            @JsonSubTypes.Type(value = GameEvent.ShowdownReveal.class, name = "showdownReveal"),
            @JsonSubTypes.Type(value = GameEvent.PotAwarded.class, name = "potAwarded"),
            @JsonSubTypes.Type(value = GameEvent.HandFinished.class, name = "handFinished")
    })
    interface GameEventMixin {
    }
}
