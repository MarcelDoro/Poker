import cards.Card;
import cards.Deck;
import cards.Rank;
import cards.Suit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests {@link Deck}: a complete 52-card deck, reproducible shuffling and fixed order for tests,
 * explicit failure when empty, and dealing five cards to 2-4 players without duplicates.
 * Covers the deck and deal part of P-T1.
 */
class DeckTest {

    private static List<Card> drawAll(Deck deck) {
        List<Card> drawn = new ArrayList<>();
        while (deck.size() > 0) {
            drawn.add(deck.draw());
        }
        return drawn;
    }

    private static List<Card> standardOrder() {
        List<Card> cards = new ArrayList<>();
        for (Rank rank : Rank.values()) {
            for (Suit suit : Suit.values()) {
                cards.add(new Card(rank, suit));
            }
        }
        return cards;
    }

    @Test
    void shuffledDeckHasAll52DistinctCardsWithoutJokers() {
        Deck deck = Deck.shuffled(new Random(1));

        assertEquals(52, deck.size());

        List<Card> drawn = drawAll(deck);
        assertEquals(52, drawn.size());
        assertEquals(new HashSet<>(standardOrder()), new HashSet<>(drawn));
    }

    @Test
    void drawingRemovesOneCardAtATime() {
        Deck deck = Deck.shuffled(new Random(1));

        deck.draw();
        assertEquals(51, deck.size());
        deck.draw();
        assertEquals(50, deck.size());
    }

    @Test
    void drawingFromEmptyDeckThrowsExplicitException() {
        Deck deck = Deck.shuffled(new Random(1));
        drawAll(deck);

        assertThrows(IllegalStateException.class, deck::draw);
    }

    @Test
    void sameSeedGivesSameOrder() {
        List<Card> first = drawAll(Deck.shuffled(new Random(123)));
        List<Card> second = drawAll(Deck.shuffled(new Random(123)));

        assertEquals(first, second);
    }

    @Test
    void differentSeedsGiveDifferentOrder() {
        List<Card> first = drawAll(Deck.shuffled(new Random(1)));
        List<Card> second = drawAll(Deck.shuffled(new Random(2)));

        assertNotEquals(first, second);
    }

    @Test
    void shuffledDeckIsNotInStandardOrder() {
        List<Card> shuffled = drawAll(Deck.shuffled(new Random(1)));

        assertNotEquals(standardOrder(), shuffled);
    }

    @Test
    void fixedOrderDeckDrawsCardsInGivenOrder() {
        List<Card> order = List.of(
                new Card(Rank.ACE, Suit.SPADES),
                new Card(Rank.KING, Suit.HEARTS),
                new Card(Rank.TWO, Suit.CLUBS));
        Deck deck = Deck.ofOrder(order);

        assertEquals(order.get(0), deck.draw());
        assertEquals(order.get(1), deck.draw());
        assertEquals(order.get(2), deck.draw());
        assertEquals(0, deck.size());
    }

    @Test
    void fixedOrderDeckIsNotAffectedByLaterChangesToTheInputList() {
        List<Card> order = new ArrayList<>(List.of(
                new Card(Rank.ACE, Suit.SPADES),
                new Card(Rank.KING, Suit.HEARTS)));
        Deck deck = Deck.ofOrder(order);

        order.clear();

        assertEquals(2, deck.size());
        assertEquals(new Card(Rank.ACE, Suit.SPADES), deck.draw());
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4})
    void dealingFiveCardsToEachPlayerCreatesNoDuplicates(int players) {
        Deck deck = Deck.shuffled(new Random(42));
        List<List<Card>> hands = new ArrayList<>();
        for (int p = 0; p < players; p++) {
            hands.add(new ArrayList<>());
        }

        for (int round = 0; round < 5; round++) {
            for (List<Card> hand : hands) {
                hand.add(deck.draw());
            }
        }

        assertEquals(52 - 5 * players, deck.size());

        List<Card> everyCard = new ArrayList<>();
        for (List<Card> hand : hands) {
            assertEquals(5, hand.size());
            everyCard.addAll(hand);
        }
        everyCard.addAll(drawAll(deck));

        assertEquals(52, everyCard.size());
        Set<Card> distinct = new HashSet<>(everyCard);
        assertEquals(52, distinct.size());
    }
}