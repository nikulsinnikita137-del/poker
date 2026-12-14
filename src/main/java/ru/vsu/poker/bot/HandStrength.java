package ru.vsu.poker.bot;

import java.util.List;
import ru.vsu.poker.card.Card;
import ru.vsu.poker.card.Rank;
import ru.vsu.poker.eval.HandEvaluator;
import ru.vsu.poker.eval.HandResult;

/**
 * Грубая оценка силы руки числом от 0 до 1. Вероятностей она не считает (это отдельная задача):
 * на префлопе берётся известная формула Чена, после флопа — категория собранной комбинации.
 * Для порога входа в банк этого достаточно: рука либо проходит порог, либо нет.
 */
public final class HandStrength {

    /** Наибольшая надбавка за старшую карманную карту. */
    private static final double KICKER_BONUS = 0.03;

    private HandStrength() {
    }

    /**
     * Оценивает руку.
     *
     * @param hole  две карманные карты
     * @param board общие карты: 0 (префлоп), 3, 4 или 5
     * @return сила руки от 0 (мусор) до 1 (непобедимая рука)
     * @throws IllegalArgumentException если карт не столько, сколько бывает в холдеме
     */
    public static double of(List<Card> hole, List<Card> board) {
        if (hole.size() != 2) {
            throw new IllegalArgumentException("Карманных карт должно быть две: " + hole.size());
        }
        if (board.size() != 0 && (board.size() < 3 || board.size() > 5)) {
            throw new IllegalArgumentException("Общих карт должно быть 0, 3, 4 или 5: " + board.size());
        }
        return board.isEmpty() ? preflop(hole.get(0), hole.get(1)) : postflop(hole, board);
    }

    /** Формула Чена: очки за старшую карту, пару, масть и «дыры», результат делится на 20 (очки пары тузов). */
    private static double preflop(Card a, Card b) {
        Card high = a.rank().compareTo(b.rank()) >= 0 ? a : b;
        Card low = high == a ? b : a;
        double score = points(high.rank());
        if (high.rank() == low.rank()) {
            score = Math.max(5, score * 2);
        } else {
            if (high.suit() == low.suit()) {
                score += 2;
            }
            int gap = high.rank().ordinal() - low.rank().ordinal() - 1;
            score -= switch (gap) {
                case 0 -> 0;
                case 1 -> 1;
                case 2 -> 2;
                case 3 -> 4;
                default -> 5;
            };
            // Близкие карты ниже дамы легче собирают стрит
            if (gap <= 1 && high.rank().ordinal() < Rank.QUEEN.ordinal()) {
                score += 1;
            }
        }
        return clamp(Math.ceil(score) / 20.0);
    }

    private static double points(Rank rank) {
        return switch (rank) {
            case ACE -> 10;
            case KING -> 8;
            case QUEEN -> 7;
            case JACK -> 6;
            default -> (rank.ordinal() + 2) / 2.0;
        };
    }

    /** Категория лучшей комбинации плюс небольшая надбавка за старшую карманную карту. */
    private static double postflop(List<Card> hole, List<Card> board) {
        List<Card> all = new java.util.ArrayList<>(hole);
        all.addAll(board);
        if (all.size() < 5) {
            // Флоп из трёх карт вместе с двумя карманными как раз даёт пять; меньше бывает только при ошибке
            throw new IllegalArgumentException("Для оценки нужно минимум пять карт");
        }
        HandResult result = HandEvaluator.evaluate(all);
        double base = switch (result.category()) {
            case HIGH_CARD -> 0.10;
            case PAIR -> 0.40;
            case TWO_PAIR -> 0.60;
            case THREE_OF_A_KIND -> 0.70;
            case STRAIGHT -> 0.80;
            case FLUSH -> 0.85;
            case FULL_HOUSE -> 0.90;
            case FOUR_OF_A_KIND -> 0.95;
            case STRAIGHT_FLUSH, ROYAL_FLUSH -> 1.0;
        };
        // Если ни одна карманная карта не входит в лучшую пятёрку, комбинация лежит на столе и есть у всех
        boolean usesHole = result.cards().stream().anyMatch(hole::contains);
        if (!usesHole) {
            base /= 2;
        }
        int highestHole = Math.max(hole.get(0).rank().ordinal(), hole.get(1).rank().ordinal());
        // Надбавка не больше 0.03, а базовые значения отстоят друг от друга минимум на 0.05: категории не пересекаются
        return clamp(base + KICKER_BONUS * highestHole / Rank.ACE.ordinal());
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
