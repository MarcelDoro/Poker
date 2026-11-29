package evaluation;

import cards.Card;

import java.util.List;
import java.util.Objects;

/**
 * Strength of a five-card poker hand: a category plus the values that break ties inside it.
 *
 * <p><strong>Responsibility:</strong> Makes two hands comparable. It is a different contract
 * from {@link Card#compareTo}: suits never decide a comparison here.</p>
 *
 * <p><strong>Tie-breaking values:</strong> cards.Rank values (2-14, ace = 14) ordered from the most to the
 * least important, for example {@code [pair, kicker1, kicker2, kicker3]} for one pair or
 * {@code [trips, pair]} for a full house. A straight holds only its top card (5 for A-2-3-4-5).</p>
 *
 * <p><strong>Ordering:</strong> By category first, then by the tie-breaking values one by one.
 * Two values that compare as {@code 0} are a tie and are also {@code equals}.</p>
 *
 * <p><strong>Mutability:</strong> Immutable; the list is copied on construction.</p>
 *
 * @param category    the hand category, never null
 * @param tiebreakers rank values in order of importance, never null
 */
public record HandValue(HandCategory category, List<Integer> tiebreakers) implements Comparable<HandValue> {

    public HandValue {
        Objects.requireNonNull(category);
        tiebreakers = List.copyOf(tiebreakers);
    }

    /**
     * Compares the strength of two hands.
     *
     * @param other the hand value to compare with
     * @return a positive number if this hand is stronger, a negative number if weaker, 0 for a tie
     */
    @Override
    public int compareTo(HandValue other) {
        int byCategory = category.compareTo(other.category);
        if (byCategory != 0) {
            return byCategory;
        }
        int common = Math.min(tiebreakers.size(), other.tiebreakers.size());
        for (int i = 0; i < common; i++) {
            int byValue = Integer.compare(tiebreakers.get(i), other.tiebreakers.get(i));
            if (byValue != 0) {
                return byValue;
            }
        }
        return Integer.compare(tiebreakers.size(), other.tiebreakers.size());
    }
}