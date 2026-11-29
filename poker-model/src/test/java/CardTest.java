import cards.Card;
import cards.Rank;
import cards.Suit;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the value-object contract of {@link Card}: equality, hashing, null rejection
 * and the technical ordering (rank first, then suit).
 */
class CardTest {

    @Test
    void cardsWithSameRankAndSuitAreEqualAndHaveSameHashCode() {
        Card a = new Card(Rank.ACE, Suit.SPADES);
        Card b = new Card(Rank.ACE, Suit.SPADES);

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    void cardsWithDifferentRankOrSuitAreNotEqual() {
        Card card = new Card(Rank.ACE, Suit.SPADES);

        assertNotEquals(new Card(Rank.KING, Suit.SPADES), card);
        assertNotEquals(new Card(Rank.ACE, Suit.HEARTS), card);
    }

    @Test
    void cardIsNotEqualToNull() {
        Card card = new Card(Rank.TEN, Suit.CLUBS);

        assertNotEquals(null, card);
    }

    @Test
    void cardRejectsNullRankAndNullSuit() {
        assertThrows(NullPointerException.class, () -> new Card(null, Suit.CLUBS));
        assertThrows(NullPointerException.class, () -> new Card(Rank.TWO, null));
    }

    @Test
    void higherRankIsGreaterRegardlessOfSuit() {
        Card kingOfClubs = new Card(Rank.KING, Suit.CLUBS);
        Card queenOfSpades = new Card(Rank.QUEEN, Suit.SPADES);

        assertTrue(kingOfClubs.compareTo(queenOfSpades) > 0);
        assertTrue(queenOfSpades.compareTo(kingOfClubs) < 0);
    }

    @Test
    void sameRankIsOrderedBySuit() {
        Card spades = new Card(Rank.NINE, Suit.SPADES);
        Card clubs = new Card(Rank.NINE, Suit.CLUBS);

        assertTrue(spades.compareTo(clubs) > 0);
        assertTrue(clubs.compareTo(spades) < 0);
    }

    @Test
    void identicalCardsCompareAsZero() {
        Card a = new Card(Rank.FIVE, Suit.DIAMONDS);
        Card b = new Card(Rank.FIVE, Suit.DIAMONDS);

        assertEquals(0, a.compareTo(b));
    }

    @Test
    void sortingUsesRankThenSuit() {
        Card twoClubs = new Card(Rank.TWO, Suit.CLUBS);
        Card twoSpades = new Card(Rank.TWO, Suit.SPADES);
        Card jackHearts = new Card(Rank.JACK, Suit.HEARTS);
        Card aceDiamonds = new Card(Rank.ACE, Suit.DIAMONDS);

        List<Card> cards = new ArrayList<>(List.of(aceDiamonds, twoSpades, jackHearts, twoClubs));
        Collections.sort(cards);

        assertEquals(List.of(twoClubs, twoSpades, jackHearts, aceDiamonds), cards);
    }
}