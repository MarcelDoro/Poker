package game;

import cards.Card;
import cards.Deck;
import exceptions.IllegalDrawException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DealerTest {

    @Test
    void dealsFiveDistinctCardsToEachOfTwoThreeAndFourPlayers() {
        for (int players = 2; players <= 4; players++) {
            Dealer dealer = new Dealer(Deck.shuffled(new Random(42)));

            List<Hand> hands = dealer.deal(players);

            assertEquals(players, hands.size());
            Set<Card> everyCard = new HashSet<>();
            for (Hand hand : hands) {
                assertEquals(5, hand.cards().size());
                everyCard.addAll(hand.cards());
            }
            assertEquals(5 * players, everyCard.size(), "duplicate cards with " + players + " players");
            assertEquals(52 - 5 * players, dealer.cardsLeft());
        }
    }

    @Test
    void dealsOneCardAtATimeInSeatOrder() {
        Dealer dealer = new Dealer(TestCards.deck("", "AS AH 7D 4C 2S", "KS KH 9D 5C 3S"));

        List<Hand> hands = dealer.deal(2);

        assertEquals(TestCards.cards("AS AH 7D 4C 2S"), hands.get(0).cards());
        assertEquals(TestCards.cards("KS KH 9D 5C 3S"), hands.get(1).cards());
    }

    @Test
    void refusesToDealFromADeckThatIsTooSmall() {
        Dealer dealer = new Dealer(Deck.ofOrder(TestCards.cards("AS AH 7D 4C 2S KS")));

        assertFalse(dealer.canDeal(2));
        assertThrows(IllegalStateException.class, () -> dealer.deal(2));
    }

    @Test
    void exchangeReplacesCardsFromTheDeckAndMovesTheOldOnesToTheDiscardPile() {
        Dealer dealer = new Dealer(TestCards.deck("AC QD JC", "AS AH 7D 4C 2S", "KS KH 9D 5C 3S"));
        List<Hand> hands = dealer.deal(2);

        dealer.exchange(hands.get(0), List.of(2, 3, 4), 3);

        assertEquals(TestCards.cards("AS AH AC QD JC"), hands.get(0).cards());
        assertEquals(TestCards.cards("7D 4C 2S"), dealer.discardPile());
        assertEquals(0, dealer.cardsLeft());
    }

    @Test
    void illegalExchangeChangesNothing() {
        Dealer dealer = new Dealer(Deck.shuffled(new Random(1)));
        Hand hand = dealer.deal(2).get(0);
        List<Card> before = hand.cards();
        int left = dealer.cardsLeft();

        assertThrows(IllegalDrawException.class, () -> dealer.exchange(hand, List.of(1, 1), 3));
        assertThrows(IllegalDrawException.class, () -> dealer.exchange(hand, List.of(0, 1, 2, 3), 3));
        assertThrows(IllegalDrawException.class, () -> dealer.exchange(hand, List.of(5), 3));

        assertEquals(before, hand.cards());
        assertEquals(left, dealer.cardsLeft());
        assertTrue(dealer.discardPile().isEmpty());
    }

    @Test
    void noCardIsEverInTwoPlacesAfterManyExchanges() {
        Dealer dealer = new Dealer(Deck.shuffled(new Random(5)));
        List<Hand> hands = dealer.deal(4);
        for (Hand hand : hands) {
            dealer.exchange(hand, List.of(0, 1, 2), 3);
        }

        List<Card> inHandsOrPile = new ArrayList<>(dealer.discardPile());
        for (Hand hand : hands) {
            inHandsOrPile.addAll(hand.cards());
        }

        assertEquals(32, inHandsOrPile.size());
        assertEquals(32, new HashSet<>(inHandsOrPile).size());
        assertEquals(52 - 32, dealer.cardsLeft());
    }
}
