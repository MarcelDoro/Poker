package game;

import java.util.List;

/**
 * A move a player can make. Pure data: the engine decides whether it is legal.
 */
public sealed interface Action {

    /** Pass without betting; only legal when no bet is pending. */
    record Check() implements Action {
    }

    /** Open the betting with one fixed bet; only legal when no bet is pending. */
    record Bet() implements Action {
    }

    /** Match the pending bet. */
    record Call() implements Action {
    }

    /** Match the pending bet and add one fixed bet; limited by the raise cap. */
    record Raise() implements Action {
    }

    /** Give up the hand. */
    record Fold() implements Action {
    }

    /**
     * Exchange cards.
     *
     * @param indices positions (0-4) of the cards to discard; empty means stand pat
     */
    record Draw(List<Integer> indices) implements Action {
        public Draw {
            indices = List.copyOf(indices);
        }
    }
}
