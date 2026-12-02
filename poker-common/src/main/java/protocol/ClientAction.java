package protocol;

import java.util.Set;

/**
 * The actions a client may send, with what each one requires: which ids it carries and which parameters it takes.
 *
 * <p>This is the dictionary of the protocol. The server decides what an action means in a given phase.</p>
 */
public enum ClientAction {
    /** Handshake; first message of a connection. */
    HELLO(IdRule.NONE, Set.of("VERSION"), Set.of()),
    /** Creates a game and seats the creator. */
    CREATE(IdRule.NONE, Set.of("NAME"), Set.of("PLAYERS")),
    /** Joins an existing game in the lobby; the game id is in the GAME field. */
    JOIN(IdRule.GAME_ONLY, Set.of("NAME"), Set.of()),
    /** The initiator starts the hand. */
    START(IdRule.BOTH, Set.of(), Set.of()),
    /** Pass without betting. */
    CHECK(IdRule.BOTH, Set.of(), Set.of()),
    /** Open the betting with one fixed bet. */
    BET(IdRule.BOTH, Set.of(), Set.of()),
    /** Match the pending bet. */
    CALL(IdRule.BOTH, Set.of(), Set.of()),
    /** Match the pending bet and add one fixed bet. */
    RAISE(IdRule.BOTH, Set.of(), Set.of()),
    /** Give up the hand. */
    FOLD(IdRule.BOTH, Set.of(), Set.of()),
    /** Exchange cards; {@code CARDS} is a list of indices or {@code -}. */
    DRAW(IdRule.BOTH, Set.of("CARDS"), Set.of()),
    /** Ask for the current state as the player may see it. */
    STATUS(IdRule.BOTH, Set.of(), Set.of()),
    /** Leave the game; counts as a fold during a hand. */
    LEAVE(IdRule.BOTH, Set.of(), Set.of()),
    /** Closes the connection; allowed with or without ids. */
    QUIT(IdRule.ANY, Set.of(), Set.of());

    /** Which of the two id fields hold a real id and which hold {@code -}. */
    enum IdRule {
        /** Both are {@code -}: nothing is assigned yet. */
        NONE {
            @Override
            boolean accepts(String game, String player) {
                return "-".equals(game) && "-".equals(player);
            }
        },
        /** A game id and {@code -} for the player. */
        GAME_ONLY {
            @Override
            boolean accepts(String game, String player) {
                return !"-".equals(game) && "-".equals(player);
            }
        },
        /** Both are real ids. */
        BOTH {
            @Override
            boolean accepts(String game, String player) {
                return !"-".equals(game) && !"-".equals(player);
            }
        },
        /** Anything well-formed. */
        ANY {
            @Override
            boolean accepts(String game, String player) {
                return true;
            }
        };

        abstract boolean accepts(String game, String player);
    }

    private final IdRule idRule;
    private final Set<String> required;
    private final Set<String> optional;

    ClientAction(IdRule idRule, Set<String> required, Set<String> optional) {
        this.idRule = idRule;
        this.required = required;
        this.optional = optional;
    }

    IdRule idRule() {
        return idRule;
    }

    /**
     * Returns the parameters that must be present.
     *
     * @return the required keys
     */
    public Set<String> required() {
        return required;
    }

    /**
     * Returns the parameters that may be present.
     *
     * @return the optional keys
     */
    public Set<String> optional() {
        return optional;
    }

    boolean accepts(String key) {
        return required.contains(key) || optional.contains(key);
    }
}
