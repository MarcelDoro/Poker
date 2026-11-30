package game;

import cards.Card;
import cards.Deck;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Deals and exchanges cards, and keeps every card in exactly one place.
 *
 * <p><strong>Responsibility:</strong> The only class that takes cards from the {@link Deck}. Dealt cards go to
 * hands, exchanged cards go to the discard pile. Because all cards come from one deck and discards never
 * return to it, no card can appear twice.</p>
 */
final class Dealer {

    private final Deck deck;
    private final List<Card> discardPile = new ArrayList<>();

    Dealer(Deck deck) {
        this.deck = Objects.requireNonNull(deck);
    }

    boolean canDeal(int players) {
        return deck.size() >= Hand.SIZE * players;
    }

    /**
     * Deals five cards to each player, one card at a time in seat order.
     *
     * @param players number of players
     * @return one hand per seat
     * @throws IllegalStateException if the deck is too small
     */
    List<Hand> deal(int players) {
        if (!canDeal(players)) {
            throw new IllegalStateException("The deck is too small to deal");
        }
        List<List<Card>> dealt = new ArrayList<>();
        for (int seat = 0; seat < players; seat++) {
            dealt.add(new ArrayList<>());
        }
        for (int card = 0; card < Hand.SIZE; card++) {
            for (List<Card> cards : dealt) {
                cards.add(deck.draw());
            }
        }
        List<Hand> hands = new ArrayList<>();
        for (List<Card> cards : dealt) {
            hands.add(new Hand(cards));
        }
        return hands;
    }

    /**
     * Exchanges cards of a hand: the chosen cards go to the discard pile and are replaced from the deck.
     *
     * @throws exceptions.IllegalDrawException if the exchange is illegal; hand, deck and pile are then unchanged
     */
    void exchange(Hand hand, List<Integer> indices, int maxDraw) {
        discardPile.addAll(hand.exchange(indices, maxDraw, deck));
    }

    List<Card> discardPile() {
        return List.copyOf(discardPile);
    }

    int cardsLeft() {
        return deck.size();
    }
}
