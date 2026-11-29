package evaluation;

import cards.Card;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Evaluates five-card poker hands.
 *
 * <p><strong>Responsibility:</strong> Turns exactly five cards into a {@link HandValue}.
 * It reads no console, knows nothing about players or the order of their moves, and never
 * picks a winner: the caller compares {@link HandValue}s and handles ties.</p>
 *
 * <p><strong>Ace:</strong> High (A-K-Q-J-10) or low (A-2-3-4-5, the lowest straight).
 * There is no wrap-around, so Q-K-A-2-3 is not a straight.</p>
 *
 * <p><strong>Suits:</strong> Used only to detect a flush; never to break ties.</p>
 *
 * <p><strong>Input order:</strong> The result does not depend on the order of the cards.</p>
 */
public final class HandEvaluator {

    private static final int HAND_SIZE = 5;
    private static final int ACE_HIGH = 14;
    private static final int WHEEL_TOP = 5;

    private HandEvaluator() {
    }

    /**
     * Evaluates a hand.
     *
     * @param hand exactly five distinct cards
     * @return the value of the hand
     * @throws NullPointerException     if the hand or a card is null
     * @throws IllegalArgumentException if the hand does not have five distinct cards
     */
    public static HandValue evaluate(List<Card> hand) {
        Objects.requireNonNull(hand);
        if (hand.size() != HAND_SIZE) {
            throw new IllegalArgumentException("A hand must have exactly 5 cards, got " + hand.size());
        }
        Set<Card> distinct = new HashSet<>(hand);
        if (distinct.size() != HAND_SIZE) {
            throw new IllegalArgumentException("A hand must not contain duplicate cards");
        }

        Map<Integer, Integer> counts = new HashMap<>();
        for (Card card : hand) {
            counts.merge(card.rank().getValue(), 1, Integer::sum);
        }
        // cards.Rank values grouped by how often they occur: bigger groups first, then higher rank first.
        List<Integer> groups = new ArrayList<>(counts.keySet());
        groups.sort((a, b) -> {
            int bySize = Integer.compare(counts.get(b), counts.get(a));
            return bySize != 0 ? bySize : Integer.compare(b, a);
        });
        List<Integer> shape = groups.stream().map(counts::get).toList();

        boolean flush = hand.stream().map(Card::suit).distinct().count() == 1;
        int straightTop = straightTop(groups);
        boolean straight = straightTop > 0;

        if (straight && flush) {
            return new HandValue(HandCategory.STRAIGHT_FLUSH, List.of(straightTop));
        }
        if (shape.equals(List.of(4, 1))) {
            return new HandValue(HandCategory.FOUR_OF_A_KIND, groups);
        }
        if (shape.equals(List.of(3, 2))) {
            return new HandValue(HandCategory.FULL_HOUSE, groups);
        }
        if (flush) {
            return new HandValue(HandCategory.FLUSH, groups);
        }
        if (straight) {
            return new HandValue(HandCategory.STRAIGHT, List.of(straightTop));
        }
        if (shape.equals(List.of(3, 1, 1))) {
            return new HandValue(HandCategory.THREE_OF_A_KIND, groups);
        }
        if (shape.equals(List.of(2, 2, 1))) {
            return new HandValue(HandCategory.TWO_PAIR, groups);
        }
        if (shape.equals(List.of(2, 1, 1, 1))) {
            return new HandValue(HandCategory.ONE_PAIR, groups);
        }
        return new HandValue(HandCategory.HIGH_CARD, groups);
    }

    /**
     * Top card of a straight, or 0 if the five rank groups are not a straight.
     * The groups are sorted by rank here because all of them have size 1 when a straight is possible.
     */
    private static int straightTop(List<Integer> groups) {
        if (groups.size() != HAND_SIZE) {
            return 0;
        }
        int highest = groups.getFirst();
        int lowest = groups.get(HAND_SIZE - 1);
        if (highest - lowest == HAND_SIZE - 1) {
            return highest;
        }
        if (groups.equals(List.of(ACE_HIGH, 5, 4, 3, 2))) {
            return WHEEL_TOP;
        }
        return 0;
    }
}