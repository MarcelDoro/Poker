package game;

import exceptions.InvalidBetException;
import exceptions.OutOfTurnException;
import exceptions.WrongPhaseException;

import java.util.Arrays;

/**
 * One fixed-limit betting round: whose turn it is, what is legal, and when the round is over.
 *
 * <p><strong>Responsibility:</strong> Pure betting bookkeeping. It never touches chips; it tells the
 * engine how many chips an action costs and records the action once the engine has checked the
 * player can pay.</p>
 *
 * <p><strong>Rules:</strong> Play starts with the first active seat and proceeds by seat. CHECK is legal
 * only when the player has already matched the current bet. BET is legal only when no bet is pending.
 * CALL needs a bet to match. RAISE needs a pending bet and is limited to {@code maxRaises} per round.
 * A bet or raise forces every other active player to act again. The round is closed when every
 * active player has acted and nobody owes more chips.</p>
 *
 * <p><strong>Seats:</strong> All methods use seat indices (0-based position at the table).</p>
 */
final class BettingRound {

    private final boolean[] active;
    private final boolean[] acted;
    private final int[] contributed;
    private final int betSize;
    private final int maxRaises;
    private int currentBet;
    private int raises;
    private int toAct;

    /**
     * Starts a round.
     *
     * @param activeSeats which seats are still in the hand; at least two
     * @param betSize     size of every bet and raise
     * @param maxRaises   raises allowed after the bet
     */
    BettingRound(boolean[] activeSeats, int betSize, int maxRaises) {
        int count = 0;
        for (boolean seat : activeSeats) {
            if (seat) {
                count++;
            }
        }
        if (count < 2) {
            throw new IllegalArgumentException("A betting round needs at least two active players");
        }
        this.active = activeSeats.clone();
        this.acted = new boolean[activeSeats.length];
        this.contributed = new int[activeSeats.length];
        this.betSize = betSize;
        this.maxRaises = maxRaises;
        advance(-1);
    }

    /** Seat that must act now, or -1 when the round is closed. */
    int toAct() {
        return toAct;
    }

    boolean isClosed() {
        return toAct == -1;
    }

    /** Amount every active player must have put in this round to stay in. */
    int currentBet() {
        return currentBet;
    }

    int contributed(int seat) {
        return contributed[seat];
    }

    /**
     * Checks an action and returns what it costs, without changing anything.
     *
     * @throws OutOfTurnException  if it is not this seat's turn
     * @throws WrongPhaseException if the action is a draw
     * @throws InvalidBetException if the action is not legal in the current betting state
     */
    int cost(int seat, Action action) {
        if (action instanceof Action.Draw) {
            throw new WrongPhaseException("Drawing is not allowed during betting");
        }
        if (seat != toAct) {
            throw new OutOfTurnException("It is not your turn");
        }
        return switch (action) {
            case Action.Check c -> {
                if (contributed[seat] != currentBet) {
                    throw new InvalidBetException("You cannot check while a bet is pending");
                }
                yield 0;
            }
            case Action.Bet b -> {
                if (currentBet != 0) {
                    throw new InvalidBetException("A bet is already pending; call, raise or fold");
                }
                yield betSize;
            }
            case Action.Call c -> {
                if (contributed[seat] == currentBet) {
                    throw new InvalidBetException("There is nothing to call");
                }
                yield currentBet - contributed[seat];
            }
            case Action.Raise r -> {
                if (currentBet == 0) {
                    throw new InvalidBetException("There is no bet to raise; use BET");
                }
                if (raises >= maxRaises) {
                    throw new InvalidBetException("The raise limit for this round has been reached");
                }
                yield currentBet - contributed[seat] + betSize;
            }
            case Action.Fold f -> 0;
            case Action.Draw d -> throw new WrongPhaseException("Drawing is not allowed during betting");
        };
    }

    /**
     * Records an action (after validating it again) and moves the turn on.
     *
     * @return chips the action costs the player
     */
    int apply(int seat, Action action) {
        int cost = cost(seat, action);
        switch (action) {
            case Action.Check c -> acted[seat] = true;
            case Action.Bet b -> {
                contributed[seat] += cost;
                currentBet = contributed[seat];
                reopen(seat);
            }
            case Action.Call c -> {
                contributed[seat] += cost;
                acted[seat] = true;
            }
            case Action.Raise r -> {
                contributed[seat] += cost;
                currentBet = contributed[seat];
                raises++;
                reopen(seat);
            }
            case Action.Fold f -> active[seat] = false;
            case Action.Draw d -> throw new IllegalStateException("Unreachable");
        }
        advance(seat);
        return cost;
    }

    /**
     * Removes a seat from the round at any time (for example, a disconnect).
     * If it was that seat's turn, the turn passes on.
     */
    void dropOut(int seat) {
        if (!active[seat]) {
            return;
        }
        active[seat] = false;
        if (toAct == seat) {
            advance(seat);
        }
    }

    private void reopen(int seat) {
        Arrays.fill(acted, false);
        acted[seat] = true;
    }

    private void advance(int from) {
        int seats = active.length;
        for (int step = 1; step <= seats; step++) {
            int seat = (from + step) % seats;
            if (active[seat] && !acted[seat]) {
                toAct = seat;
                return;
            }
        }
        toAct = -1;
    }
}
