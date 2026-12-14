package ru.vsu.poker.bot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import ru.vsu.poker.card.Card;
import ru.vsu.poker.card.Rank;
import ru.vsu.poker.card.Suit;

/** Оценка силы руки: порядок рук разумный, числа всегда в границах, неверный ввод отвергается. */
class HandStrengthTest {

    private static List<Card> cards(String text) {
        List<Card> result = new ArrayList<>();
        for (int i = 0; i < text.length(); i += 2) {
            result.add(Card.parse(text.substring(i, i + 2)));
        }
        return result;
    }

    private static double pre(String hole) {
        return HandStrength.of(cards(hole), List.of());
    }

    private static double post(String hole, String board) {
        return HandStrength.of(cards(hole), cards(board));
    }

    @Test
    void pocketAcesAreTheStrongestStartingHand() {
        assertEquals(1.0, pre("AsAd"), 1e-9);
    }

    @Test
    void worstStartingHandIsAlmostZero() {
        assertTrue(pre("7c2d") <= 0.05, "72 разномастные: " + pre("7c2d"));
    }

    @Test
    void startingHandsAreOrderedSensibly() {
        assertTrue(pre("AsAd") > pre("KsKd"));
        assertTrue(pre("KsKd") > pre("AsKs"));
        assertTrue(pre("AsKs") > pre("AsKd"), "одномастные сильнее разномастных");
        assertTrue(pre("AsKd") > pre("QsJd"));
        assertTrue(pre("2s2d") > pre("7c2d"), "даже маленькая пара сильнее мусора");
        assertTrue(pre("9s8s") > pre("9s4d"), "соединённые одномастные сильнее разрозненных");
    }

    @Test
    void startingHandDoesNotDependOnCardOrder() {
        assertEquals(pre("AsKd"), pre("KdAs"), 1e-9);
        assertEquals(pre("9s8s"), pre("8s9s"), 1e-9);
    }

    @Test
    void everyStartingHandIsBetweenZeroAndOne() {
        List<Card> deck = new ArrayList<>();
        for (Suit s : Suit.values()) {
            for (Rank r : Rank.values()) {
                deck.add(new Card(r, s));
            }
        }
        for (int i = 0; i < deck.size(); i++) {
            for (int j = i + 1; j < deck.size(); j++) {
                double v = HandStrength.of(List.of(deck.get(i), deck.get(j)), List.of());
                assertTrue(v >= 0.0 && v <= 1.0, deck.get(i) + " " + deck.get(j) + " : " + v);
            }
        }
    }

    @Test
    void madeHandsAreOrderedByCategoryAfterTheFlop() {
        double highCard = post("AdKc", "2s7h9c");
        double pair = post("AdKc", "Ks7h9c");
        double twoPair = post("AdKc", "KsAh9c");
        double trips = post("KdKc", "Ks7h9c");
        double straight = post("8d7c", "6s5h4c");
        double flush = post("AsKs", "2s7sTs");
        double fullHouse = post("KdKc", "Ks7h7c");
        double quads = post("KdKc", "KsKh9c");
        double straightFlush = post("9s8s", "7s6s5s");
        assertTrue(highCard < pair);
        assertTrue(pair < twoPair);
        assertTrue(twoPair < trips);
        assertTrue(trips < straight);
        assertTrue(straight < flush);
        assertTrue(flush < fullHouse);
        assertTrue(fullHouse < quads);
        assertTrue(quads < straightFlush);
    }

    @Test
    void kickerBonusNeverLiftsHandIntoNextCategory() {
        // Самая слабая рука категории (старшая карманная — двойка) всё равно сильнее самой сильной предыдущей
        double weakestPair = post("2d3c", "2s7h9c");
        double strongestHighCard = post("AdKc", "2s7h9c");
        double weakestTwoPair = post("2d3c", "2s3h9c");
        double strongestPair = post("AdKc", "Ks7h9c");
        assertTrue(weakestPair > strongestHighCard);
        assertTrue(weakestTwoPair > strongestPair);
    }

    @Test
    void postflopValuesStayInsideZeroAndOne() {
        assertTrue(post("AsKs", "QsJsTs") <= 1.0, "роял-флеш");
        assertTrue(post("7c2d", "3h4s9d") >= 0.0);
    }

    @Test
    void handThatLiesOnTheBoardIsWorthLessThanTheSameHandInYourHand() {
        double boardStraight = post("2d2c", "6s7h8c9dTs");     // стрит на столе: он есть у всех
        double ownStraight = post("Td9c", "6s7h8c2dKs");       // стрит собран своими картами
        assertTrue(boardStraight < ownStraight, boardStraight + " < " + ownStraight);
    }

    @Test
    void higherKickerCardGivesSlightlyMore() {
        assertTrue(post("AdKc", "2s7h9c") > post("5dKc", "2s7h9c"));
    }

    @Test
    void worksOnTurnAndRiver() {
        assertTrue(post("AsKs", "2s7sTs9d") > 0.8);
        assertTrue(post("AsKs", "2s7sTs9dQh") > 0.8);
    }

    @Test
    void wrongNumberOfCardsIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> HandStrength.of(cards("As"), List.of()));
        assertThrows(IllegalArgumentException.class, () -> HandStrength.of(cards("AsKdQh"), List.of()));
        assertThrows(IllegalArgumentException.class, () -> HandStrength.of(cards("AsKd"), cards("2s7h")));
        assertThrows(IllegalArgumentException.class, () -> HandStrength.of(cards("AsKd"), cards("2s7h9c3d4s5h")));
    }
}
