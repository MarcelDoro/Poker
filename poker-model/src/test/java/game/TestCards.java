package game;

import cards.Card;
import cards.Deck;
import cards.Rank;
import cards.Suit;

import java.util.ArrayList;
import java.util.List;

/**
 * Test helpers: cards and fixed decks written as text, e.g. {@code "KS QD 9C 5H 2C"}
 * (ranks 2-9 T J Q K A, suits S H D C).
 */
final class TestCards {

    private TestCards() {
    }

    static List<Card> cards(String text) {
        List<Card> result = new ArrayList<>();
        if (text.isBlank()) {
            return result;
        }
        for (String token : text.trim().split("\\s+")) {
            result.add(new Card(rank(token.charAt(0)), suit(token.charAt(1))));
        }
        return result;
    }

    /**
     * Builds a deck that deals the given hands (card by card, seat by seat, like the engine does)
     * and then continues with the stock cards.
     */
    static Deck deck(String stock, String... hands) {
        List<List<Card>> dealt = new ArrayList<>();
        for (String hand : hands) {
            dealt.add(cards(hand));
        }
        List<Card> order = new ArrayList<>();
        for (int card = 0; card < 5; card++) {
            for (List<Card> hand : dealt) {
                order.add(hand.get(card));
            }
        }
        order.addAll(cards(stock));
        return Deck.ofOrder(order);
    }

    private static Rank rank(char c) {
        return switch (c) {
            case '2' -> Rank.TWO;
            case '3' -> Rank.THREE;
            case '4' -> Rank.FOUR;
            case '5' -> Rank.FIVE;
            case '6' -> Rank.SIX;
            case '7' -> Rank.SEVEN;
            case '8' -> Rank.EIGHT;
            case '9' -> Rank.NINE;
            case 'T' -> Rank.TEN;
            case 'J' -> Rank.JACK;
            case 'Q' -> Rank.QUEEN;
            case 'K' -> Rank.KING;
            case 'A' -> Rank.ACE;
            default -> throw new IllegalArgumentException("Unknown rank " + c);
        };
    }

    private static Suit suit(char c) {
        return switch (c) {
            case 'S' -> Suit.SPADES;
            case 'H' -> Suit.HEARTS;
            case 'D' -> Suit.DIAMONDS;
            case 'C' -> Suit.CLUBS;
            default -> throw new IllegalArgumentException("Unknown suit " + c);
        };
    }
}
