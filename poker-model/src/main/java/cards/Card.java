package cards;

import java.util.Objects;

public record Card(Rank rank, Suit suit) implements Comparable<Card> {
    public Card {
        Objects.requireNonNull(rank);
        Objects.requireNonNull(suit);
    }
    @Override
    public int compareTo(Card o) {
        int c = Integer.compare(rank.getValue(), o.rank.getValue());
        return c != 0 ? c : Integer.compare(suit.getValue(), o.suit.getValue());
    }
}