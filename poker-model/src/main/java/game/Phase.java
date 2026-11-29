package game;

/**
 * Phases of one hand of five-card draw.
 *
 * <p>Normal path: LOBBY, ANTE, DEAL, BET1, DRAW, BET2, SHOWDOWN, PAYOUT, END.
 * If all but one player fold, the hand goes straight from a betting or draw phase to PAYOUT.
 * ANTE, DEAL, SHOWDOWN and PAYOUT are passed through inside a single engine call, so they are
 * visible only in {@link Game#phaseHistory()}.</p>
 */
public enum Phase {
    LOBBY, ANTE, DEAL, BET1, DRAW, BET2, SHOWDOWN, PAYOUT, END
}
