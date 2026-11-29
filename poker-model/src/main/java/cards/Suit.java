package cards;

public enum Suit {
    SPADES(4),
    HEARTS(3),
    DIAMONDS(2),
    CLUBS(1);

    private final int value;

    Suit(int value) {
        this.value = value;
    }

    int getValue() {
        return value;
    }
}
