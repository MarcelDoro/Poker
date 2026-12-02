package server;

import cards.Card;
import cards.Rank;
import cards.Suit;

import java.util.ArrayList;
import java.util.List;

/**
 * Card text of the protocol: a rank character and a suit character, for example {@code AS} or {@code TD}.
 *
 * <p>Ranks are {@code 2-9 T J Q K A}, suits are {@code C D H S}. Lists are separated by commas.</p>
 */
final class CardCodes {

    private CardCodes() {
    }

    /** Writes one card, for example {@code 7H}. */
    static String encode(Card card) {
        return String.valueOf(rankChar(card.rank())) + suitChar(card.suit());
    }

    /** Writes cards separated by commas. */
    static String encode(List<Card> cards) {
        List<String> parts = new ArrayList<>();
        for (Card card : cards) {
            parts.add(encode(card));
        }
        return String.join(",", parts);
    }

    /**
     * Reads one card.
     *
     * @throws IllegalArgumentException if the text is not a card
     */
    static Card decode(String text) {
        if (text.length() != 2) {
            throw new IllegalArgumentException("Not a card: " + text);
        }
        return new Card(rank(text.charAt(0)), suit(text.charAt(1)));
    }

    /** Reads cards separated by commas. */
    static List<Card> decodeAll(String text) {
        List<Card> cards = new ArrayList<>();
        for (String part : text.split(",")) {
            cards.add(decode(part));
        }
        return cards;
    }

    private static char rankChar(Rank rank) {
        return switch (rank) {
            case TWO -> '2';
            case THREE -> '3';
            case FOUR -> '4';
            case FIVE -> '5';
            case SIX -> '6';
            case SEVEN -> '7';
            case EIGHT -> '8';
            case NINE -> '9';
            case TEN -> 'T';
            case JACK -> 'J';
            case QUEEN -> 'Q';
            case KING -> 'K';
            case ACE -> 'A';
        };
    }

    private static char suitChar(Suit suit) {
        return switch (suit) {
            case CLUBS -> 'C';
            case DIAMONDS -> 'D';
            case HEARTS -> 'H';
            case SPADES -> 'S';
        };
    }

    private static Rank rank(char c) {
        for (Rank rank : Rank.values()) {
            if (rankChar(rank) == c) {
                return rank;
            }
        }
        throw new IllegalArgumentException("Unknown rank " + c);
    }

    private static Suit suit(char c) {
        for (Suit suit : Suit.values()) {
            if (suitChar(suit) == c) {
                return suit;
            }
        }
        throw new IllegalArgumentException("Unknown suit " + c);
    }
}
