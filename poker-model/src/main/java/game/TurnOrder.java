package game;

import java.util.Arrays;

/**
 * Whose turn it is: which seats are still in and which of them have already had their turn.
 *
 * <p><strong>Responsibility:</strong> Answers "who moves now?" and "is everybody done?". It knows nothing
 * about chips or cards, so the same class orders both the betting rounds and the draw.</p>
 *
 * <p><strong>Rules:</strong> Seats are visited in seat order, wrapping around at the end. Each seat is
 * visited once until {@link #everyoneActsAgain()} (used after a bet or raise). A seat that is removed
 * (fold, disconnect) is never visited again. When every seat that is in has had its turn,
 * {@link #current()} is -1.</p>
 *
 * <p><strong>Seats:</strong> 0-based positions at the table.</p>
 */
final class TurnOrder {

    private final boolean[] in;
    private final boolean[] done;
    private int current;

    /**
     * Creates the order.
     *
     * @param seatsIn which seats are in; the first of them moves first
     */
    TurnOrder(boolean[] seatsIn) {
        this.in = seatsIn.clone();
        this.done = new boolean[seatsIn.length];
        this.current = nextAfter(-1);
    }

    /** Seat that must move now, or -1 when everybody has had their turn. */
    int current() {
        return current;
    }

    boolean isFinished() {
        return current == -1;
    }

    boolean isIn(int seat) {
        return in[seat];
    }

    int inCount() {
        int count = 0;
        for (boolean seat : in) {
            if (seat) {
                count++;
            }
        }
        return count;
    }

    /** The current seat has taken its turn; the turn passes to the next seat that has not moved yet. */
    void finishTurn() {
        if (isFinished()) {
            throw new IllegalStateException("Everybody has already had their turn");
        }
        done[current] = true;
        current = nextAfter(current);
    }

    /** Everybody who is still in must move again (after a bet or raise). The current seat stays current. */
    void everyoneActsAgain() {
        Arrays.fill(done, false);
    }

    /** Takes a seat out for good. If it was that seat's turn, the turn passes on. */
    void remove(int seat) {
        if (!in[seat]) {
            return;
        }
        in[seat] = false;
        if (seat == current) {
            current = nextAfter(seat);
        }
    }

    private int nextAfter(int from) {
        int seats = in.length;
        for (int step = 1; step <= seats; step++) {
            int seat = (from + step) % seats;
            if (in[seat] && !done[seat]) {
                return seat;
            }
        }
        return -1;
    }
}
