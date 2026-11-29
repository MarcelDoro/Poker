package game;

/**
 * Rules of one game: the settings that do not change while the game is played.
 *
 * <p><strong>Betting model:</strong> fixed-limit. Every bet or raise is exactly {@code betSize};
 * a betting round allows one bet and at most {@code maxRaises} raises. There is no all-in, so the
 * starting stack must cover the worst case:
 * {@code startingChips >= ante + 2 * (1 + maxRaises) * betSize}.</p>
 *
 * <p><strong>Mutability:</strong> Immutable; validated on construction.</p>
 *
 * @param players       number of players, 2-4
 * @param ante          chips every player puts in the pot before the deal, at least 1
 * @param betSize       size of every bet and raise, at least 1
 * @param maxRaises     raises allowed per betting round after the bet, at least 0
 * @param startingChips chips each player starts the game with
 * @param maxDraw       most cards a player may exchange, 0-5
 */
public record GameConfig(int players, int ante, int betSize, int maxRaises, int startingChips, int maxDraw) {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 4;

    public GameConfig {
        if (players < MIN_PLAYERS || players > MAX_PLAYERS) {
            throw new IllegalArgumentException("Players must be between 2 and 4, got " + players);
        }
        if (ante < 1) {
            throw new IllegalArgumentException("Ante must be at least 1");
        }
        if (betSize < 1) {
            throw new IllegalArgumentException("Bet size must be at least 1");
        }
        if (maxRaises < 0) {
            throw new IllegalArgumentException("Max raises must not be negative");
        }
        if (maxDraw < 0 || maxDraw > Hand.SIZE) {
            throw new IllegalArgumentException("Max draw must be between 0 and " + Hand.SIZE);
        }
        int required = requiredChips(ante, betSize, maxRaises);
        if (startingChips < required) {
            throw new IllegalArgumentException(
                    "Starting chips must be at least " + required + " (ante + 2 x (1 + maxRaises) x betSize)");
        }
    }

    /**
     * Default rules: ante 1, bet 5, two raises, 100 starting chips, exchange up to 3 cards.
     *
     * @param players number of players, 2-4
     * @return the default configuration
     */
    public static GameConfig defaults(int players) {
        return new GameConfig(players, 1, 5, 2, 100, 3);
    }

    /**
     * Chips a player can be forced to put in during one hand under fixed-limit betting.
     *
     * @return ante plus the largest possible contribution to two betting rounds
     */
    public static int requiredChips(int ante, int betSize, int maxRaises) {
        return ante + 2 * (1 + maxRaises) * betSize;
    }
}
