package server;

import cards.Card;
import cards.Rank;
import cards.Suit;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CardCodesTest {

    @Test
    void writesRankAndSuit() {
        assertEquals("AS", CardCodes.encode(new Card(Rank.ACE, Suit.SPADES)));
        assertEquals("TD", CardCodes.encode(new Card(Rank.TEN, Suit.DIAMONDS)));
        assertEquals("7H", CardCodes.encode(new Card(Rank.SEVEN, Suit.HEARTS)));
        assertEquals("2C", CardCodes.encode(new Card(Rank.TWO, Suit.CLUBS)));
        assertEquals("KS", CardCodes.encode(new Card(Rank.KING, Suit.SPADES)));
    }

    @Test
    void everyCardSurvivesARoundTrip() {
        for (Rank rank : Rank.values()) {
            for (Suit suit : Suit.values()) {
                Card card = new Card(rank, suit);
                assertEquals(card, CardCodes.decode(CardCodes.encode(card)));
            }
        }
    }

    @Test
    void everyCardHasItsOwnText() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Rank rank : Rank.values()) {
            for (Suit suit : Suit.values()) {
                seen.add(CardCodes.encode(new Card(rank, suit)));
            }
        }
        assertEquals(52, seen.size());
    }

    @Test
    void listsAreSeparatedByCommas() {
        List<Card> cards = CardCodes.decodeAll("AS,TD,7H,7C,2S");

        assertEquals(5, cards.size());
        assertEquals("AS,TD,7H,7C,2S", CardCodes.encode(cards));
    }

    @Test
    void badTextIsRejected() {
        for (String text : List.of("", "A", "ASS", "1S", "AX", "as", "10H", "A S")) {
            assertThrows(IllegalArgumentException.class, () -> CardCodes.decode(text));
        }
    }
}
