package game;

import cards.Card;
import cards.Deck;
import evaluation.HandCategory;
import exceptions.IllegalDrawException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HandTest {

    private static Hand hand(String text) {
        return new Hand(TestCards.cards(text));
    }

    @Test
    void needsFiveDistinctCards() {
        assertThrows(IllegalArgumentException.class, () -> hand("AS KS QS JS"));
        assertThrows(IllegalArgumentException.class, () -> hand("AS KS QS JS TS 9S"));
        assertThrows(IllegalArgumentException.class, () -> hand("AS AS QS JS TS"));
    }

    @Test
    void exposedCardsCannotBeModified() {
        Hand hand = hand("AS KS QS JS TS");

        assertThrows(UnsupportedOperationException.class, () -> hand.cards().clear());
        assertEquals(5, hand.cards().size());
    }

    @Test
    void exchangeReplacesChosenCardsWithTopDeckCardsAndReturnsTheDiscards() {
        Hand hand = hand("AS AH 7D 4C 2S");
        Deck stock = Deck.ofOrder(TestCards.cards("KD QD JD"));

        List<Card> discarded = hand.exchange(List.of(2, 3, 4), 3, stock);

        assertEquals(TestCards.cards("7D 4C 2S"), discarded);
        assertEquals(TestCards.cards("AS AH KD QD JD"), hand.cards());
        assertEquals(0, stock.size());
    }

    @Test
    void standingPatChangesNothing() {
        Hand hand = hand("AS AH 7D 4C 2S");
        Deck stock = Deck.ofOrder(TestCards.cards("KD QD JD"));

        List<Card> discarded = hand.exchange(List.of(), 3, stock);

        assertEquals(List.of(), discarded);
        assertEquals(TestCards.cards("AS AH 7D 4C 2S"), hand.cards());
        assertEquals(3, stock.size());
    }

    @Test
    void illegalExchangesAreRejectedWithoutAnyPartialChange() {
        List<List<Integer>> illegal = List.of(
                List.of(0, 1, 2, 3),   // more than the limit
                List.of(1, 1),         // duplicate index
                List.of(0, 5),         // index too large
                List.of(0, -1));       // negative index

        for (List<Integer> indices : illegal) {
            Hand hand = hand("AS AH 7D 4C 2S");
            Deck stock = Deck.ofOrder(TestCards.cards("KD QD JD TD"));

            assertThrows(IllegalDrawException.class, () -> hand.exchange(indices, 3, stock));

            assertEquals(TestCards.cards("AS AH 7D 4C 2S"), hand.cards(), "hand changed for " + indices);
            assertEquals(4, stock.size(), "deck changed for " + indices);
        }
    }

    @Test
    void exchangeFailsWithoutChangesWhenTheDeckIsTooSmall() {
        Hand hand = hand("AS AH 7D 4C 2S");
        Deck stock = Deck.ofOrder(TestCards.cards("KD"));

        assertThrows(IllegalDrawException.class, () -> hand.exchange(List.of(0, 1), 3, stock));

        assertEquals(TestCards.cards("AS AH 7D 4C 2S"), hand.cards());
        assertEquals(1, stock.size());
    }

    @Test
    void valueIsTheEvaluationOfTheCurrentCards() {
        assertEquals(HandCategory.FULL_HOUSE, hand("AS AH AD KC KS").value().category());
        assertEquals(HandCategory.HIGH_CARD, hand("AS KH 9D 5C 2S").value().category());
    }
}
