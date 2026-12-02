package server;

import cards.Card;
import cards.Deck;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Fixed decks for the tests; a client can never choose them. */
final class Decks {

    private Decks() {
    }

    /**
     * A supplier of decks that deal the given hands (card by card, seat by seat) and continue with the stock.
     * Every call makes a new deck.
     */
    static Supplier<Deck> fixed(String stock, String... hands) {
        return () -> {
            List<List<Card>> dealt = new ArrayList<>();
            for (String hand : hands) {
                dealt.add(CardCodes.decodeAll(hand.trim().replace(' ', ',')));
            }
            List<Card> order = new ArrayList<>();
            for (int card = 0; card < 5; card++) {
                for (List<Card> hand : dealt) {
                    order.add(hand.get(card));
                }
            }
            order.addAll(CardCodes.decodeAll(stock.trim().replace(' ', ',')));
            return Deck.ofOrder(order);
        };
    }

    /** Alice (seat 0) draws into three aces, Bob (seat 1) into three kings: Alice wins. */
    static Supplier<Deck> aliceWins() {
        return fixed("AC QD JC KD 2H", "AS AH 7D 4C 2S", "KS KH 9D 5C 3S");
    }
}
