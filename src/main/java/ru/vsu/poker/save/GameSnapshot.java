package ru.vsu.poker.save;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import ru.vsu.poker.event.GameEvent;
import ru.vsu.poker.event.HandLog;
import ru.vsu.poker.game.Blinds;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.Position;
import ru.vsu.poker.game.Table;
import ru.vsu.poker.replay.HandReplayer;
import ru.vsu.poker.replay.ReplayedPosition;
import ru.vsu.poker.sim.CountingRandom;

/**
 * Состояние партии между раздачами: всё, чтобы продолжить игру так, будто её не прерывали.
 * Хранится в JSON (см. {@link SnapshotStore}).
 *
 * <p>Кроме стеков, кнопки и состояния генератора случайных чисел в снимок входит весь журнал событий с начала
 * партии. Это не лишний груз, а проверка: при создании снимка журнал проигрывается заново
 * ({@link HandReplayer}) и должен дать те же стеки, кнопку и номер раздачи. Файл, который правили руками
 * или который повредился, не пройдёт проверку.
 *
 * @param version     версия формата файла
 * @param bots        название набора ботов (его разбирает консольное приложение, снимок его не трактует)
 * @param blinds      размеры блайндов
 * @param random      состояние генератора случайных чисел
 * @param players     игроки по местам: имя, стартовый стек и стек сейчас
 * @param button      место кнопки в последней раздаче (-1, если раздач не было)
 * @param handNumber  номер последней сыгранной раздачи (0, если раздач не было)
 * @param events      журнал всех событий партии по порядку
 */
public record GameSnapshot(int version, String bots, Blinds blinds, RandomState random,
                           List<PlayerState> players, int button, int handNumber, List<GameEvent> events) {

    /** Текущая версия формата файла. */
    public static final int VERSION = 1;

    /**
     * Состояние генератора случайных чисел.
     *
     * @param seed  зерно
     * @param draws сколько шагов генератор уже сделал
     */
    public record RandomState(long seed, long draws) {
        public RandomState {
            if (draws < 0) {
                throw new IllegalArgumentException("Число шагов генератора не может быть отрицательным: " + draws);
            }
        }
    }

    /**
     * Игрок в снимке.
     *
     * @param name          имя
     * @param startingStack стек в начале партии (по нему проигрывается журнал)
     * @param stack         стек сейчас
     */
    public record PlayerState(String name, int startingStack, int stack) {
        public PlayerState {
            Objects.requireNonNull(name, "name");
            if (startingStack < 0 || stack < 0) {
                throw new IllegalArgumentException("Стеки не могут быть отрицательными: " + name);
            }
        }
    }

    /**
     * Партия, восстановленная из снимка.
     *
     * @param table  стол между раздачами
     * @param random генератор случайных чисел, продолженный с того же места
     * @param log    журнал событий до сохранения; новые события дописываются в него
     */
    public record Restored(Table table, CountingRandom random, HandLog log) {
    }

    public GameSnapshot {
        if (version != VERSION) {
            throw new IllegalArgumentException("Неизвестная версия снимка: " + version
                    + " (поддерживается " + VERSION + ")");
        }
        Objects.requireNonNull(bots, "bots");
        Objects.requireNonNull(blinds, "blinds");
        Objects.requireNonNull(random, "random");
        players = List.copyOf(players);
        events = List.copyOf(events);
        if (players.size() < Position.MIN_PLAYERS || players.size() > Position.MAX_PLAYERS) {
            throw new IllegalArgumentException("Игроков должно быть от " + Position.MIN_PLAYERS + " до "
                    + Position.MAX_PLAYERS + ": " + players.size());
        }
        if (handNumber < 0 || button < -1 || button >= players.size() || (handNumber == 0) != (button == -1)) {
            throw new IllegalArgumentException("Кнопка (" + button + ") и номер раздачи (" + handNumber
                    + ") не согласованы");
        }
        checkAgainstLog(players, button, handNumber, events);
    }

    /** Проигрывает журнал и сверяет результат с тем, что записано в снимке. */
    private static void checkAgainstLog(List<PlayerState> players, int button, int handNumber,
                                        List<GameEvent> events) {
        ReplayedPosition replayed = HandReplayer.replay(
                players.stream().map(PlayerState::startingStack).toList(), events);
        if (replayed.handNumber() != handNumber || replayed.button() != button) {
            throw new IllegalArgumentException("Журнал не сходится со снимком: по журналу раздача "
                    + replayed.handNumber() + ", кнопка " + replayed.button() + ", а в снимке раздача "
                    + handNumber + ", кнопка " + button);
        }
        if (handNumber > 0 && !replayed.handOver()) {
            throw new IllegalArgumentException("Последняя раздача в журнале не закончена: "
                    + "сохранять можно только между раздачами");
        }
        if (!replayed.stacks().equals(players.stream().map(PlayerState::stack).toList())) {
            throw new IllegalArgumentException("Журнал не сходится со снимком: по журналу стеки "
                    + replayed.stacks() + ", а в снимке "
                    + players.stream().map(PlayerState::stack).toList());
        }
    }

    /**
     * Снимает состояние партии. Партия должна стоять между раздачами.
     *
     * @param bots           название набора ботов
     * @param startingStacks стеки в начале партии по местам
     * @param table          стол
     * @param random         генератор случайных чисел партии
     * @param log            журнал всех событий партии с самого начала
     * @return снимок
     * @throws IllegalStateException    если раздача сейчас идёт
     * @throws IllegalArgumentException если журнал не сходится со столом
     */
    public static GameSnapshot capture(String bots, List<Integer> startingStacks, Table table,
                                       CountingRandom random, HandLog log) {
        if (table.phase() != null && !table.isHandOver()) {
            throw new IllegalStateException("Сохранять можно только между раздачами");
        }
        List<PlayerState> players = new ArrayList<>();
        for (Player p : table.players()) {
            players.add(new PlayerState(p.name(), startingStacks.get(p.seat()), p.stack()));
        }
        return new GameSnapshot(VERSION, bots, table.blinds(), new RandomState(random.seed(), random.draws()),
                players, table.button(), table.handNumber(), log.events());
    }

    /**
     * Восстанавливает партию: стол, генератор и журнал.
     *
     * @return партия, готовая к следующей раздаче
     */
    public Restored restore() {
        CountingRandom restoredRandom = new CountingRandom(random.seed(), random.draws());
        List<Player> restoredPlayers = new ArrayList<>();
        for (int seat = 0; seat < players.size(); seat++) {
            restoredPlayers.add(new Player(seat, players.get(seat).name(), players.get(seat).stack()));
        }
        Table table = Table.resume(restoredPlayers, blinds, restoredRandom, button, handNumber);
        return new Restored(table, restoredRandom, new HandLog(events));
    }
}
