import cards.Card;
import cards.Rank;
import cards.Suit;
import evaluation.HandCategory;
import evaluation.HandEvaluator;
import evaluation.HandValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests {@link HandEvaluator} and {@link HandValue} on controlled hands (P-T2).
 * Hands are written as text, e.g. {@code "KS QD 9C 5H 2C"} (rank: 2-9 T J Q K A, suit: S H D C).
 */
class HandEvaluatorTest {

    private static Rank rankOf(char c) {
        return switch (c) {
            case '2' -> Rank.TWO;
            case '3' -> Rank.THREE;
            case '4' -> Rank.FOUR;
            case '5' -> Rank.FIVE;
            case '6' -> Rank.SIX;
            case '7' -> Rank.SEVEN;
            case '8' -> Rank.EIGHT;
            case '9' -> Rank.NINE;
            case 'T' -> Rank.TEN;
            case 'J' -> Rank.JACK;
            case 'Q' -> Rank.QUEEN;
            case 'K' -> Rank.KING;
            case 'A' -> Rank.ACE;
            default -> throw new IllegalArgumentException("Unknown rank " + c);
        };
    }

    private static Suit suitOf(char c) {
        return switch (c) {
            case 'S' -> Suit.SPADES;
            case 'H' -> Suit.HEARTS;
            case 'D' -> Suit.DIAMONDS;
            case 'C' -> Suit.CLUBS;
            default -> throw new IllegalArgumentException("Unknown suit " + c);
        };
    }

    private static List<Card> hand(String text) {
        List<Card> cards = new ArrayList<>();
        for (String token : text.trim().split("\\s+")) {
            cards.add(new Card(rankOf(token.charAt(0)), suitOf(token.charAt(1))));
        }
        return cards;
    }

    private static HandValue value(String text) {
        return HandEvaluator.evaluate(hand(text));
    }

    private static void assertStronger(String stronger, String weaker) {
        assertTrue(value(stronger).compareTo(value(weaker)) > 0, stronger + " should beat " + weaker);
        assertTrue(value(weaker).compareTo(value(stronger)) < 0, weaker + " should lose to " + stronger);
    }

    private static void assertTie(String first, String second) {
        assertEquals(0, value(first).compareTo(value(second)), first + " should tie with " + second);
        assertEquals(0, value(second).compareTo(value(first)));
        assertEquals(value(first), value(second));
    }

    // ---------------------------------------------------------------- Categories

    @ParameterizedTest
    @CsvSource({
            "5H 6H 7H 8H 9H, STRAIGHT_FLUSH",
            "TS JS QS KS AS, STRAIGHT_FLUSH",
            "9S 9H 9D 9C KS, FOUR_OF_A_KIND",
            "KS KH KD 2C 2S, FULL_HOUSE",
            "AH 9H 7H 4H 2H, FLUSH",
            "5S 6H 7D 8C 9S, STRAIGHT",
            "7S 7H 7D KC 2S, THREE_OF_A_KIND",
            "JS JH 4D 4C AS, TWO_PAIR",
            "TS TH 8D 5C 2S, ONE_PAIR",
            "AS KD 9C 5H 3D, HIGH_CARD"
    })
    void recognisesEveryCategory(String cards, HandCategory expected) {
        assertEquals(expected, value(cards).category());
    }

    @Test
    void storesTiebreakersFromMostToLeastImportant() {
        assertEquals(List.of(11, 14, 7, 4), value("JS JH AD 7C 4S").tiebreakers());
        assertEquals(List.of(13, 9), value("KS KH KD 9C 9S").tiebreakers());
        assertEquals(List.of(12, 4, 14), value("QS QH 4D 4C AS").tiebreakers());
    }

    // ---------------------------------------------------- Comparison within a category

    @Test
    void higherCategoryAlwaysBeatsLowerCategory() {
        assertStronger("2S 2H 2D 2C 3S", "AS AH AD KC KS");   // four of a kind > full house
        assertStronger("AS AH AD KC KS", "AH KH QH JH 9H");   // full house > flush
        assertStronger("2H 4H 6H 8H TH", "AS KD QC JH 9D");   // flush > high card
        assertStronger("3S 3H 3D 4C 5S", "AS AH KD KC QS");   // three of a kind > two pair
        assertStronger("2S 2H 3D 4C 6S", "AS KD QC JH 9D");   // pair > high card
    }

    @Test
    void pairIsDecidedByPairRankThenKickers() {
        assertStronger("KS KH 3D 4C 6S", "QS QH AD JC TS");   // pair rank beats kickers
        assertStronger("9S 9H AD 4C 6S", "9D 9C KD QC JS");   // first kicker
        assertStronger("9S 9H AD KC 6S", "9D 9C AC QC JS");   // second kicker
        assertStronger("9S 9H AD KC 7S", "9D 9C AC KS 6H");   // third kicker
    }

    @Test
    void twoPairIsDecidedByHighPairThenLowPairThenKicker() {
        assertStronger("KS KH 2D 2C 3S", "QS QH JD JC AS");   // higher top pair
        assertStronger("KS KH QD QC 3S", "KD KC JD JC AS");   // lower pair
        assertStronger("KS KH QD QC 4S", "KD KC QS QH 3D");   // kicker
    }

    @Test
    void threeOfAKindAndFullHouseAreDecidedByTheTripletFirst() {
        assertStronger("8S 8H 8D 2C 3S", "7S 7H 7D AC KS");
        assertStronger("3S 3H 3D 2C 2S", "2D 2H 2C AC AS");   // full house: trips matter, not the pair
        assertStronger("3S 3H 3D AC AS", "3C 3D 3H KC KS");   // same trips: pair decides
    }

    @Test
    void fourOfAKindIsDecidedByQuadsThenKicker() {
        assertStronger("5S 5H 5D 5C 2S", "4S 4H 4D 4C AS");
        assertStronger("5S 5H 5D 5C 3S", "5S 5H 5D 5C 2D");
    }

    @Test
    void flushAndHighCardAreComparedCardByCardFromTheHighest() {
        assertStronger("AH KH 9H 5H 2H", "KS QS JS TS 8S");
        assertStronger("AH KH 9H 5H 3H", "AS KS 9S 5S 2S");   // only the lowest card differs
        assertStronger("AS KD 9C 5H 3D", "AD KC 9H 5D 2S");   // high card down to the fifth card
    }

    @Test
    void resultDoesNotDependOnTheOrderOfTheInputCards() {
        List<Card> cards = hand("JS JH AD 7C 4S");
        HandValue expected = HandEvaluator.evaluate(cards);
        Random random = new Random(7);

        for (int i = 0; i < 20; i++) {
            Collections.shuffle(cards, random);
            assertEquals(expected, HandEvaluator.evaluate(cards));
        }
    }

    @Test
    void aceCountsHighInTheBroadwayStraight() {
        HandValue broadway = value("TS JH QD KC AS");
        assertEquals(HandCategory.STRAIGHT, broadway.category());
        assertEquals(List.of(14), broadway.tiebreakers());
    }

    @Test
    void aceCountsLowInTheWheelWhichIsTheLowestStraight() {
        HandValue wheel = value("AS 2H 3D 4C 5S");
        assertEquals(HandCategory.STRAIGHT, wheel.category());
        assertEquals(List.of(5), wheel.tiebreakers());

        assertStronger("2S 3H 4D 5C 6S", "AS 2H 3D 4C 5S");   // 6-high beats the wheel
        assertStronger("AS 2H 3D 4C 5S", "KS KH KD 3C 2S");   // wheel still beats three of a kind
        assertStronger("TS JH QD KC AS", "9S TH JD QC KS");   // ace-high beats king-high
    }

    @Test
    void straightFlushIncludingRoyalAndWheelFlush() {
        assertEquals(HandCategory.STRAIGHT_FLUSH, value("AH 2H 3H 4H 5H").category());
        assertEquals(List.of(5), value("AH 2H 3H 4H 5H").tiebreakers());
        assertStronger("TH JH QH KH AH", "9S TS JS QS KS");
        assertStronger("9S TS JS QS KS", "9H 9D 9C 9S 2S");   // straight flush > four of a kind
    }

    @Test
    void wrapAroundSequencesAreNotStraights() {
        assertEquals(HandCategory.HIGH_CARD, value("QS KH AD 2C 3S").category());
        assertEquals(HandCategory.HIGH_CARD, value("KS AH 2D 3C 4S").category());
        assertEquals(HandCategory.HIGH_CARD, value("JS QH KD AC 2S").category());
    }

    @Test
    void pairInsideASequenceIsNotAStraight() {
        assertEquals(HandCategory.ONE_PAIR, value("5S 5H 6D 7C 8S").category());
    }

    @Test
    void handsWithTheSameRanksInDifferentSuitsTie() {
        assertTie("KS QD 9C 5H 2C", "KH QC 9S 5D 2D");
        assertTie("9S 9H AD KC 7S", "9D 9C AC KS 7H");
        assertTie("5S 6H 7D 8C 9S", "5H 6D 7C 8S 9D");
    }

    @Test
    void suitNeverBreaksATie() {
        // Spades are higher than clubs in cards.Card.compareTo, but not in poker.
        assertTie("KS QS 9H 5D 2C", "KC QC 9D 5H 2S");
    }

    @Test
    void tieAndOrderingAreConsistent() {
        HandValue first = value("KS QD 9C 5H 2C");
        HandValue second = value("KH QC 9S 5D 2D");
        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertNotEquals(first, value("KS QD 9C 5H 3C"));
    }

    @Test
    void tiebreakersListCannotBeChangedFromOutside() {
        HandValue value = value("KS QD 9C 5H 2C");
        assertThrows(UnsupportedOperationException.class, () -> value.tiebreakers().add(1));
    }

    @Test
    void rejectsHandsThatDoNotHaveFiveCards() {
        assertThrows(IllegalArgumentException.class, () -> HandEvaluator.evaluate(hand("AS KS QS JS")));
        assertThrows(IllegalArgumentException.class, () -> HandEvaluator.evaluate(hand("AS KS QS JS TS 9S")));
    }

    @Test
    void rejectsHandsWithDuplicateCards() {
        assertThrows(IllegalArgumentException.class, () -> HandEvaluator.evaluate(hand("AS AS QS JS TS")));
    }

    @Test
    void rejectsNullHand() {
        assertThrows(NullPointerException.class, () -> HandEvaluator.evaluate(null));
    }
}