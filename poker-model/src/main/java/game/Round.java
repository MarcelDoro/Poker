package game;

import exceptions.InvalidBetException;
import exceptions.OutOfTurnException;

/**
 * One fixed-limit betting round: what each move costs, what is legal, and when the round is over.
 *
 * <p><strong>Responsibility:</strong> Betting rules only. It never touches chips; it tells {@link Game} how many
 * chips a move costs, and records the move once the game has checked that the player can pay. The order of
 * play is delegated to a {@link TurnOrder}.</p>
 *
 * <p><strong>Rules:</strong> CHECK is legal only when the player has already matched the current bet. BET is
 * legal only when no bet is pending. CALL needs a bet to match. RAISE needs a pending bet and is limited to
 * {@code maxRaises} per round. A bet or raise makes every other player act again. The round is closed when
 * every player who is still in has acted since the last bet or raise.</p>
 */
final class Round {

    private final TurnOrder turn;
    private final int[] contributed;
    private final int betSize;
    private final int maxRaises;
    private int currentBet;
    private int raises;

    /**
     * Starts a round.
     *
     * @param seatsIn   which seats are still in the hand; at least two
     * @param betSize   size of every bet and raise
     * @param maxRaises raises allowed after the bet
     */
    Round(boolean[] seatsIn, int betSize, int maxRaises) {
        this.turn = new TurnOrder(seatsIn);
        if (turn.inCount() < 2) {
            throw new IllegalArgumentException("A betting round needs at least two players");
        }
        this.contributed = new int[seatsIn.length];
        this.betSize = betSize;
        this.maxRaises = maxRaises;
    }

    /** Seat that must move now, or -1 when the round is closed. */
    int currentSeat() {
        return turn.current();
    }

    boolean isClosed() {
        return turn.isFinished();
    }

    /** Amount every player must have put in during this round to stay in. */
    int currentBet() {
        return currentBet;
    }

    /**
     * Chips a seat must add to match the current bet.
     *
     * @param seat seat number
     * @return the gap between the current bet and what the seat has put in; 0 if there is nothing to match
     */
    int owed(int seat) {
        return currentBet - contributed[seat];
    }

    /**
     * Checks a move and returns what it costs, without changing anything.
     *
     * @throws OutOfTurnException  if it is not this seat's turn
     * @throws InvalidBetException if the move is not legal in the current betting state
     */
    int cost(int seat, Move move) {
        if (seat != turn.current()) {
            throw new OutOfTurnException("It is not your turn");
        }
        return switch (move) {
            case CHECK -> {
                if (contributed[seat] != currentBet) {
                    throw new InvalidBetException("You cannot check while a bet is pending");
                }
                yield 0;
            }
            case BET -> {
                if (currentBet != 0) {
                    throw new InvalidBetException("A bet is already pending; call, raise or fold");
                }
                yield betSize;
            }
            case CALL -> {
                if (contributed[seat] == currentBet) {
                    throw new InvalidBetException("There is nothing to call");
                }
                yield currentBet - contributed[seat];
            }
            case RAISE -> {
                if (currentBet == 0) {
                    throw new InvalidBetException("There is no bet to raise; use BET");
                }
                if (raises >= maxRaises) {
                    throw new InvalidBetException("The raise limit for this round has been reached");
                }
                yield currentBet - contributed[seat] + betSize;
            }
            case FOLD -> 0;
        };
    }

    /**
     * Records a move (after checking it again) and passes the turn on.
     *
     * @return chips the move costs the player
     */
    int apply(int seat, Move move) {
        int cost = cost(seat, move);
        if (move == Move.FOLD) {
            turn.remove(seat);
            return 0;
        }
        contributed[seat] += cost;
        if (move == Move.BET || move == Move.RAISE) {
            currentBet = contributed[seat];
            if (move == Move.RAISE) {
                raises++;
            }
            turn.everyoneActsAgain();
        }
        turn.finishTurn();
        return cost;
    }

    /** Removes a seat from the round at any time (for example, a disconnect). */
    void dropOut(int seat) {
        turn.remove(seat);
    }
}
