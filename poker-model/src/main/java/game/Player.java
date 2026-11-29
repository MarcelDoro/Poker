package game;

import exceptions.InsufficientChipsException;

/**
 * A player at the table: identity, chips, hand and whether they are still in the hand.
 *
 * <p><strong>Responsibility:</strong> Holds the player's own state. Only {@link Game} changes it
 * (the mutators are package-private), so chips only move through the engine.</p>
 */
public final class Player {

    private final int id;
    private final String name;
    private int chips;
    private boolean folded;
    private Hand hand;
    private int cardsDrawn = -1;

    Player(int id, String name, int chips) {
        this.id = id;
        this.name = name;
        this.chips = chips;
    }

    public int id() {
        return id;
    }

    public String name() {
        return name;
    }

    public int chips() {
        return chips;
    }

    public boolean folded() {
        return folded;
    }

    /** The player's cards, or null before the deal. Package-private: never leaked to clients. */
    Hand hand() {
        return hand;
    }

    /** Cards exchanged in the draw phase, or -1 if the player has not drawn yet. */
    int cardsDrawn() {
        return cardsDrawn;
    }

    void setHand(Hand hand) {
        this.hand = hand;
    }

    void setCardsDrawn(int count) {
        this.cardsDrawn = count;
    }

    void fold() {
        this.folded = true;
    }

    /**
     * Takes chips from the player.
     *
     * @throws IllegalArgumentException   if the amount is negative
     * @throws InsufficientChipsException if the player has fewer chips; chips are then unchanged
     */
    void pay(int amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("Amount must not be negative");
        }
        if (amount > chips) {
            throw new InsufficientChipsException("game.Player " + id + " has " + chips + " chips, needs " + amount);
        }
        chips -= amount;
    }

    void receive(int amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("Amount must not be negative");
        }
        chips += amount;
    }
}
