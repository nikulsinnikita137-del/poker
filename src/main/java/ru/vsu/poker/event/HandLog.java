package ru.vsu.poker.event;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Журнал партии: все события по порядку. Подписывается на события как обычный {@link Consumer}
 * (например, в {@code GameRunner}), а потом отдаёт их для сохранения в JSON или повтора партии.
 */
public final class HandLog implements Consumer<GameEvent> {
    private final List<GameEvent> events = new ArrayList<>();

    /** Создаёт пустой журнал. */
    public HandLog() {
    }

    /**
     * Создаёт журнал из готовых событий (например, прочитанных из JSON).
     *
     * @param events события по порядку
     */
    public HandLog(Collection<? extends GameEvent> events) {
        this.events.addAll(events);
    }

    /**
     * Дописывает событие в конец журнала.
     *
     * @param event событие
     */
    @Override
    public void accept(GameEvent event) {
        events.add(Objects.requireNonNull(event, "event"));
    }

    /**
     * Дописывает несколько событий по порядку.
     *
     * @param newEvents события
     */
    public void addAll(Collection<? extends GameEvent> newEvents) {
        newEvents.forEach(this::accept);
    }

    /**
     * Все события по порядку (только для чтения; список меняется вместе с журналом).
     *
     * @return все события по порядку (только для чтения; список меняется вместе с журналом)
     */
    public List<GameEvent> events() {
        return Collections.unmodifiableList(events);
    }

    /**
     * Сколько событий записано.
     *
     * @return сколько событий записано
     */
    public int size() {
        return events.size();
    }

    /**
     * События одной раздачи: от {@link GameEvent.HandStarted} до {@link GameEvent.HandFinished} включительно.
     * Если раздача ещё не закончена, возвращаются события до конца журнала.
     *
     * @param handNumber номер раздачи (с единицы)
     * @return копия событий раздачи
     * @throws IllegalArgumentException если такой раздачи в журнале нет
     */
    public List<GameEvent> hand(int handNumber) {
        int start = -1;
        for (int i = 0; i < events.size(); i++) {
            if (events.get(i) instanceof GameEvent.HandStarted started && started.handNumber() == handNumber) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            throw new IllegalArgumentException("В журнале нет раздачи " + handNumber);
        }
        int end = events.size();
        for (int i = start + 1; i < events.size(); i++) {
            if (events.get(i) instanceof GameEvent.HandFinished finished && finished.handNumber() == handNumber) {
                end = i + 1;
                break;
            }
        }
        return List.copyOf(events.subList(start, end));
    }

    /**
     * Сколько раздач начато (по числу событий {@link GameEvent.HandStarted}).
     *
     * @return сколько раздач начато (по числу событий {@link GameEvent.HandStarted})
     */
    public int handsStarted() {
        return (int) events.stream().filter(e -> e instanceof GameEvent.HandStarted).count();
    }
}
