package game;

import cards.Card;
import cards.Deck;
import evaluation.HandEvaluator;
import evaluation.HandValue;
import exceptions.IllegalDrawException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The five cards a player holds.
 *
 * <p><strong>Responsibility:</strong> Keeps the cards and performs the exchange. An exchange is
 * validated completely before anything changes: an illegal draw leaves both the hand and the deck
 * untouched (no partial exchange).</p>
 *
 * <p><strong>Mutability:</strong> Mutable only through the package-private {@code exchange}.</p>
 */
public final class Hand {

    public static final int SIZE = 5;

    private final List<Card> cards;

    /**
     * Creates a hand.
     *
     * @param cards exactly five distinct cards
     * @throws IllegalArgumentException if there are not five distinct cards
     */
    public Hand(List<Card> cards) {
        Objects.requireNonNull(cards);
        if (cards.size() != SIZE) {
            throw new IllegalArgumentException("A hand has exactly " + SIZE + " cards");
        }
        if (new HashSet<>(cards).size() != SIZE) {
            throw new IllegalArgumentException("A hand must not contain duplicate cards");
        }
        this.cards = new ArrayList<>(cards);
    }

    /**
     * Returns the cards.
     *
     * @return an unmodifiable snapshot of the current cards
     */
    public List<Card> cards() {
        return Collections.unmodifiableList(new ArrayList<>(cards));
    }

    /**
     * Evaluates the hand.
     *
     * @return the poker value of the current cards
     */
    public HandValue value() {
        return HandEvaluator.evaluate(cards);
    }

    /**
     * Replaces the cards at the given positions with cards drawn from the deck.
     *
     * @param indices positions to discard; at most {@code maxDraw}, distinct, each 0-4
     * @param maxDraw most cards that may be exchanged
     * @param deck    where the replacements come from
     * @return the discarded cards
     * @throws IllegalDrawException if the exchange is illegal; hand and deck are then unchanged
     */
    List<Card> exchange(List<Integer> indices, int maxDraw, Deck deck) {
        validate(indices, maxDraw);
        if (deck.size() < indices.size()) {
            throw new IllegalDrawException("Not enough cards left in the deck");
        }
        List<Card> discarded = new ArrayList<>();
        for (int index : indices) {
            discarded.add(cards.get(index));
            cards.set(index, deck.draw());
        }
        return discarded;
    }

    private static void validate(List<Integer> indices, int maxDraw) {
        if (indices.size() > maxDraw) {
            throw new IllegalDrawException("You may exchange at most " + maxDraw + " cards");
        }
        Set<Integer> seen = new HashSet<>();
        for (int index : indices) {
            if (index < 0 || index >= SIZE) {
                throw new IllegalDrawException("Card index out of range: " + index);
            }
            if (!seen.add(index)) {
                throw new IllegalDrawException("Duplicate card index: " + index);
            }
        }
    }
}
