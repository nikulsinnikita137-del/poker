package ru.vsu.poker.console;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import ru.vsu.poker.bot.Bot;
import ru.vsu.poker.bot.CallingStationBot;
import ru.vsu.poker.bot.RandomBot;
import ru.vsu.poker.bot.ThresholdBot;
import ru.vsu.poker.event.HandLog;
import ru.vsu.poker.game.Blinds;
import ru.vsu.poker.game.Player;
import ru.vsu.poker.game.Position;
import ru.vsu.poker.game.Table;
import ru.vsu.poker.json.JsonFormatException;
import ru.vsu.poker.save.GameSnapshot;
import ru.vsu.poker.save.SnapshotStore;
import ru.vsu.poker.sim.CountingRandom;
import ru.vsu.poker.sim.GameRunner;
import ru.vsu.poker.sim.Simulation;
import ru.vsu.poker.sim.SimulationReport;
import ru.vsu.poker.sim.Strategy;

/**
 * Консольное приложение: прогон партии с журналом. Играют встроенные боты, а при ключе {@code --human}
 * на месте 0 сидит человек.
 *
 * <p>Ключи: {@code --seed N} (зерно, по умолчанию 42), {@code --hands N} (число раздач, по умолчанию 5),
 * {@code --players N} (от 2 до 9, по умолчанию 4), {@code --stack N} (стартовый стек, по умолчанию 1000), {@code --bots random|threshold}
 * (какие боты играют, по умолчанию random),
 * {@code --save FILE} (сохранить партию после раздач), {@code --load FILE} (продолжить сохранённую партию),
 * {@code --simulate N} (сыграть N независимых раздач и вывести статистику по стратегиям),
 * {@code --parallel} (считать эти раздачи параллельно),
 * {@code --human}, {@code --help}.
 */
public final class ConsoleApp {
    private static final String[] NAMES =
            {"Анна", "Борис", "Вика", "Глеб", "Дима", "Егор", "Жанна", "Зоя", "Игорь"};
    private static final Blinds BLINDS = new Blinds(10, 20);

    private ConsoleApp() {
    }

    /**
     * Точка входа.
     *
     * @param args ключи командной строки
     */
    public static void main(String[] args) {
        System.exit(run(args, System.in, System.out));
    }

    /**
     * Запускает приложение; вынесено из {@code main}, чтобы его можно было проверять тестами.
     *
     * @param args ключи командной строки
     * @param in   откуда читать команды человека
     * @param out  куда писать журнал
     * @return код возврата: 0 — успех, 1 — ввод закончился, 2 — неверные ключи, 3 — ошибка файла сохранения
     */
    public static int run(String[] args, InputStream in, PrintStream out) {
        Options options;
        try {
            options = Options.parse(args);
        } catch (IllegalArgumentException e) {
            out.println("Ошибка: " + e.getMessage());
            out.println(Options.USAGE);
            return 2;
        }
        if (options.help) {
            out.println(Options.USAGE);
            return 0;
        }

        if (options.simulate > 0) {
            return simulate(options, out);
        }

        Game game;
        try {
            game = options.load != null ? loadGame(options) : newGame(options);
        } catch (UncheckedIOException | JsonFormatException | IllegalArgumentException e) {
            out.println("Ошибка: " + e.getMessage());
            return 3;
        }
        Table table = game.table;
        List<Player> players = table.players();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in));
        List<Bot> bots = new ArrayList<>();
        for (int seat = 0; seat < players.size(); seat++) {
            bots.add(options.human && seat == 0 ? new HumanBot(reader, out) : botFor(game.bots, seat, game.random));
        }
        // Человеку показываем только его карты; в симуляции журнал открытый
        Set<Integer> visible = options.human ? Set.of(0)
                : players.stream().map(Player::seat).collect(java.util.stream.Collectors.toSet());
        EventFormatter formatter = new EventFormatter(players, visible);
        GameRunner runner = new GameRunner(table, bots, event -> {
            game.log.accept(event);
            formatter.format(event).forEach(out::println);
        });

        if (game.resumed) {
            out.println("Продолжение партии из файла " + options.load + ". Игроков: " + players.size()
                    + ", сыграно раздач: " + table.handNumber() + ", блайнды: " + table.blinds().smallBlind()
                    + "/" + table.blinds().bigBlind() + ", зерно: " + game.random.seed());
        } else {
            out.println("Техасский холдем. Игроков: " + options.players + ", стек: " + options.stack
                    + ", блайнды: " + BLINDS.smallBlind() + "/" + BLINDS.bigBlind() + ", зерно: " + options.seed);
        }
        int played;
        try {
            played = runner.playHands(options.hands);
        } catch (IllegalStateException e) {
            out.println(e.getMessage());
            return 1;
        }

        out.println();
        out.println("Итоги после " + played + " раздач:");
        players.stream()
                .sorted(Comparator.comparingInt(Player::stack).reversed())
                .forEach(p -> out.println("  " + p.name() + ": " + p.stack()));
        if (played < options.hands) {
            out.println("Игра закончилась раньше: остался один игрок с фишками.");
        }
        if (options.save != null) {
            try {
                SnapshotStore.write(Path.of(options.save), GameSnapshot.capture(
                        game.bots, game.startingStacks, table, game.random, game.log));
            } catch (UncheckedIOException | JsonFormatException | IllegalArgumentException e) {
                out.println("Ошибка: " + e.getMessage());
                return 3;
            }
            out.println("Партия сохранена в файл " + options.save + " (сыграно раздач: " + table.handNumber() + ").");
        }
        return 0;
    }

    /** Режим {@code --simulate}: независимые раздачи, в конце статистика. Журнал раздач не печатается. */
    private static int simulate(Options options, PrintStream out) {
        List<Strategy> lineup = lineup(options.bots, options.players);
        Simulation simulation = new Simulation(lineup, BLINDS, options.stack, options.seed);
        out.println("Симуляция: " + options.simulate + " раздач, игроков: " + options.players + ", стек: "
                + options.stack + ", блайнды: " + BLINDS.smallBlind() + "/" + BLINDS.bigBlind()
                + ", зерно: " + options.seed);
        SimulationReport report = options.parallel ? simulation.runParallel(options.simulate)
                : simulation.run(options.simulate);
        ReportFormatter.format(report).forEach(out::println);
        return 0;
    }

    /**
     * Стратегии для симуляции, по одной на место. Повторяющиеся названия нумеруются («Случайный», «Случайный 2»),
     * потому что в статистике каждая стратегия должна быть отдельной строкой.
     */
    private static List<Strategy> lineup(String kind, int seats) {
        List<Strategy> result = new ArrayList<>();
        java.util.Map<String, Integer> used = new java.util.HashMap<>();
        for (int seat = 0; seat < seats; seat++) {
            String base;
            java.util.function.Function<Random, Bot> factory;
            if (kind.equals("threshold")) {
                switch (seat % 4) {
                    case 0 -> {
                        base = "Осторожный";
                        factory = r -> ThresholdBot.tight();
                    }
                    case 1 -> {
                        base = "Свободный";
                        factory = r -> ThresholdBot.loose();
                    }
                    case 2 -> {
                        base = "Агрессивный";
                        factory = r -> ThresholdBot.aggressive();
                    }
                    default -> {
                        base = "Колл-станция";
                        factory = r -> new CallingStationBot();
                    }
                }
            } else if (seat % 2 == 0) {
                base = "Случайный";
                factory = RandomBot::new;
            } else {
                base = "Колл-станция";
                factory = r -> new CallingStationBot();
            }
            int number = used.merge(base, 1, Integer::sum);
            result.add(new Strategy(number == 1 ? base : base + " " + number, factory));
        }
        return result;
    }

    /** Партия: стол, единственный генератор случайных чисел, журнал и то, что нужно для сохранения. */
    private record Game(Table table, CountingRandom random, HandLog log, String bots,
                        List<Integer> startingStacks, boolean resumed) {
    }

    /** Новая партия. Генератор один на всё: из него тасуется колода и берутся решения случайных ботов. */
    private static Game newGame(Options options) {
        CountingRandom random = new CountingRandom(options.seed);
        List<Player> players = new ArrayList<>();
        for (int seat = 0; seat < options.players; seat++) {
            players.add(new Player(seat, options.human && seat == 0 ? "Игрок" : NAMES[seat], options.stack));
        }
        return new Game(new Table(players, BLINDS, random), random, new HandLog(), options.bots,
                Collections.nCopies(options.players, options.stack), false);
    }

    /** Партия из файла сохранения: стол, генератор и журнал продолжаются с того же места. */
    private static Game loadGame(Options options) {
        GameSnapshot snapshot = SnapshotStore.read(Path.of(options.load));
        GameSnapshot.Restored restored = snapshot.restore();
        return new Game(restored.table(), restored.random(), restored.log(), snapshot.bots(),
                snapshot.players().stream().map(GameSnapshot.PlayerState::startingStack).toList(), true);
    }

    /**
     * Выбирает бота для места. Набор {@code threshold}: осторожный, свободный, агрессивный и «колл-станция» по кругу.
     * Набор {@code random}: случайные боты на чётных местах и «колл-станции» на нечётных.
     */
    private static Bot botFor(String kind, int seat, Random random) {
        if (kind.equals("threshold")) {
            return switch (seat % 4) {
                case 0 -> ThresholdBot.tight();
                case 1 -> ThresholdBot.loose();
                case 2 -> ThresholdBot.aggressive();
                default -> new CallingStationBot();
            };
        }
        return seat % 2 == 0 ? new RandomBot(random) : new CallingStationBot();
    }

    /** Разобранные ключи командной строки. */
    private static final class Options {
        static final String USAGE = """
                Использование: ConsoleApp [--seed N] [--hands N] [--players 2..9] [--stack N] [--bots random|threshold] [--save FILE] [--load FILE] [--simulate N [--parallel]] [--human]
                  --seed N      зерно генератора (одно зерно — одна и та же партия), по умолчанию 42
                  --hands N     сколько раздач сыграть, по умолчанию 5
                  --players N   число игроков от 2 до 9, по умолчанию 4
                  --stack N     стартовый стек, по умолчанию 1000
                  --bots KIND   random — случайные боты и колл-станции (по умолчанию);
                                threshold — боты с разными порогами входа в банк
                  --save FILE   после раздач сохранить партию в файл (JSON)
                  --load FILE   продолжить партию из файла: игроки, стеки, зерно и боты берутся из него,
                                поэтому --seed, --players, --stack и --bots с --load не указываются
                  --simulate N  сыграть N независимых раздач и вывести статистику по стратегиям
                                (доля выигранных банков, средний банк, частота вскрытия); с --hands, --save,
                                --load и --human не сочетается
                  --parallel    с --simulate: считать раздачи параллельно (результат тот же, что без ключа)
                  --human       вы играете за место 0 (команды вводятся в консоли)""";

        long seed = 42;
        int hands = 5;
        int players = 4;
        int stack = 1000;
        String bots = "random";
        String save;
        String load;
        int simulate;
        boolean parallel;
        boolean human;
        boolean help;
        /** Ключи, которые указал пользователь (нужно, чтобы отказать в тех, что не сочетаются с --load). */
        final Set<String> given = new HashSet<>();

        static Options parse(String[] args) {
            Options o = new Options();
            for (int i = 0; i < args.length; i++) {
                o.given.add(args[i]);
                switch (args[i]) {
                    case "--seed" -> o.seed = number(args, ++i, "--seed");
                    case "--hands" -> o.hands = (int) bounded(args, ++i, "--hands", 1, 100_000);
                    case "--players" -> o.players =
                            (int) bounded(args, ++i, "--players", Position.MIN_PLAYERS, NAMES.length);
                    case "--stack" -> o.stack = (int) bounded(args, ++i, "--stack", 1, 1_000_000);
                    case "--bots" -> o.bots = kind(args, ++i);
                    case "--save" -> o.save = text(args, ++i, "--save");
                    case "--load" -> o.load = text(args, ++i, "--load");
                    case "--simulate" -> o.simulate = (int) bounded(args, ++i, "--simulate", 1, 1_000_000);
                    case "--parallel" -> o.parallel = true;
                    case "--human" -> o.human = true;
                    case "--help", "-h" -> o.help = true;
                    default -> throw new IllegalArgumentException("неизвестный ключ: " + args[i]);
                }
            }
            if (o.parallel && o.simulate == 0) {
                throw new IllegalArgumentException("--parallel работает только вместе с --simulate");
            }
            if (o.simulate > 0) {
                for (String key : List.of("--hands", "--save", "--load", "--human")) {
                    if (o.given.contains(key)) {
                        throw new IllegalArgumentException(key + " нельзя указывать вместе с --simulate");
                    }
                }
            }
            if (o.load != null) {
                for (String key : List.of("--seed", "--players", "--stack", "--bots")) {
                    if (o.given.contains(key)) {
                        throw new IllegalArgumentException(key + " нельзя указывать вместе с --load: "
                                + "игроки, стеки, зерно и боты берутся из файла");
                    }
                }
            }
            return o;
        }

        private static String text(String[] args, int index, String key) {
            if (index >= args.length || args[index].isBlank()) {
                throw new IllegalArgumentException("после " + key + " нужно имя файла");
            }
            return args[index];
        }

        private static String kind(String[] args, int index) {
            if (index >= args.length) {
                throw new IllegalArgumentException("после --bots нужно random или threshold");
            }
            if (!args[index].equals("random") && !args[index].equals("threshold")) {
                throw new IllegalArgumentException("--bots: «" + args[index] + "», нужно random или threshold");
            }
            return args[index];
        }

        private static long number(String[] args, int index, String key) {
            if (index >= args.length) {
                throw new IllegalArgumentException("после " + key + " нужно число");
            }
            try {
                return Long.parseLong(args[index]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(key + ": «" + args[index] + "» — не число");
            }
        }

        private static long bounded(String[] args, int index, String key, long min, long max) {
            long value = number(args, index, key);
            if (value < min || value > max) {
                throw new IllegalArgumentException(key + " должно быть от " + min + " до " + max);
            }
            return value;
        }
    }
}
