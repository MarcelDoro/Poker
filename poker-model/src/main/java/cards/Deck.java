package cards;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public final class Deck {
    private final List<Card> cards;

    private Deck(List<Card> cards) {
        this.cards = new ArrayList<>(cards);
    }

    /** Standard 52-card deck in a random order given by rnd. */
    public static Deck shuffled(Random rnd) {
        List<Card> all = new ArrayList<>();
        for (Rank rank : Rank.values()) {
            for (Suit suit : Suit.values()) {
                all.add(new Card(rank, suit));
            }
        }
        Collections.shuffle(all, rnd);
        return new Deck(all);
    }

    /** cards.Deck with a fixed order (first element is drawn first). For tests. */
    public static Deck ofOrder(List<Card> order) {
        List<Card> reversed = new ArrayList<>(order);
        Collections.reverse(reversed);   // draw() takes from the end
        return new Deck(reversed);
    }

    /** Removes and returns the top card. */
    public Card draw() {
        if (cards.isEmpty()) {
            throw new IllegalStateException("cards.Deck is empty");
        }
        return cards.removeLast();
    }

    public int size() {
        return cards.size();
    }
}