package ru.vsu.poker.console;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import ru.vsu.poker.sim.SimulationReport;

/** Превращает отчёт симуляции в строки для консоли. Числа всегда с точкой, чтобы вывод не зависел от локали. */
public final class ReportFormatter {

    private ReportFormatter() {
    }

    /**
     * Форматирует отчёт.
     *
     * @param report отчёт симуляции
     * @return строки для печати
     */
    public static List<String> format(SimulationReport report) {
        List<String> lines = new ArrayList<>();
        lines.add("");
        lines.add("Итоги симуляции (" + report.hands() + " раздач):");
        lines.add(String.format(Locale.ROOT, "  Средний банк: %.1f (от %d до %d)",
                report.averagePot(), report.minPot(), report.maxPot()));
        lines.add(String.format(Locale.ROOT, "  Вскрытие карт: %d из %d (%.1f%%)",
                report.showdowns(), report.hands(), report.showdownFrequency() * 100));
        lines.add("  Стратегии (доля выигранных банков, средняя прибыль за раздачу):");
        int width = report.strategies().stream().mapToInt(s -> s.name().length()).max().orElse(0);
        for (SimulationReport.StrategyStats s : report.strategies()) {
            lines.add(String.format(Locale.ROOT, "    %-" + width + "s  %5.1f%% (%d)  %+8.1f",
                    s.name(), s.potsWonShare() * 100, s.potsWon(), s.averageNet()));
        }
        lines.add("  Доли могут в сумме превышать 100%: при ничьей банк выигрывают сразу несколько игроков.");
        return lines;
    }
}
