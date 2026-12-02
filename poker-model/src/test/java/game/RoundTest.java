package game;

import exceptions.InvalidBetException;
import exceptions.OutOfTurnException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoundTest {

    private static final Move CHECK = Move.CHECK;
    private static final Move BET = Move.BET;
    private static final Move CALL = Move.CALL;
    private static final Move RAISE = Move.RAISE;
    private static final Move FOLD = Move.FOLD;

    private static Round threeSeats() {
        return new Round(new boolean[]{true, true, true}, 5, 2);
    }

    @Test
    void owedIsTheGapToTheCurrentBet() {
        Round round = threeSeats();
        assertEquals(0, round.owed(0));

        round.apply(0, BET);
        assertEquals(0, round.owed(0));
        assertEquals(5, round.owed(1));
        round.apply(1, RAISE);
        assertEquals(5, round.owed(0));    // has 5 in, the bet is now 10
        assertEquals(0, round.owed(1));
        assertEquals(10, round.owed(2));
    }

    @Test
    void startsAtTheFirstActiveSeat() {
        assertEquals(0, threeSeats().currentSeat());
        assertEquals(1, new Round(new boolean[]{false, true, true}, 5, 2).currentSeat());
    }

    @Test
    void needsAtLeastTwoActivePlayers() {
        assertThrows(IllegalArgumentException.class,
                () -> new Round(new boolean[]{true, false, false}, 5, 2));
    }

    @Test
    void roundWhereEveryoneChecksIsClosed() {
        Round round = threeSeats();

        assertEquals(0, round.apply(0, CHECK));
        assertFalse(round.isClosed());
        round.apply(1, CHECK);
        round.apply(2, CHECK);

        assertTrue(round.isClosed());
        assertEquals(-1, round.currentSeat());
    }

    @Test
    void betIsMatchedByCallsAndThenTheRoundCloses() {
        Round round = threeSeats();

        assertEquals(5, round.apply(0, BET));
        assertEquals(5, round.currentBet());
        assertEquals(1, round.currentSeat());
        assertEquals(5, round.apply(1, CALL));
        assertEquals(5, round.apply(2, CALL));

        assertTrue(round.isClosed());
    }

    @Test
    void raiseCostsTheCallPlusOneBetAndReopensTheAction() {
        Round round = threeSeats();

        round.apply(0, BET);
        assertEquals(10, round.apply(1, RAISE));   // call 5 + raise 5
        assertEquals(10, round.currentBet());
        assertEquals(2, round.currentSeat());
        assertEquals(10, round.apply(2, CALL));
        assertEquals(0, round.currentSeat());            // the opener must answer the raise
        assertFalse(round.isClosed());
        assertEquals(5, round.apply(0, CALL));

        assertTrue(round.isClosed());
    }

    @Test
    void raiseCapIsEnforcedButCallingRemainsPossible() {
        Round round = threeSeats();
        round.apply(0, BET);
        round.apply(1, RAISE);
        round.apply(2, RAISE);   // second raise: cap reached

        assertThrows(InvalidBetException.class, () -> round.apply(0, RAISE));
        assertEquals(10, round.apply(0, CALL));
    }

    @Test
    void illegalBettingActionsAreRejectedWithoutChangingTheRound() {
        Round round = threeSeats();

        assertThrows(InvalidBetException.class, () -> round.apply(0, CALL));    // nothing to call
        assertThrows(InvalidBetException.class, () -> round.apply(0, RAISE));   // nothing to raise
        round.apply(0, BET);
        assertThrows(InvalidBetException.class, () -> round.apply(1, CHECK));   // bet pending
        assertThrows(InvalidBetException.class, () -> round.apply(1, BET));     // bet pending

        assertEquals(1, round.currentSeat());
        assertEquals(5, round.currentBet());
    }

    @Test
    void actingOutOfTurnIsRejected() {
        Round round = threeSeats();

        assertThrows(OutOfTurnException.class, () -> round.apply(1, CHECK));
        assertThrows(OutOfTurnException.class, () -> round.cost(2, BET));
        assertEquals(0, round.currentSeat());
    }

    @Test
    void foldingRemovesThePlayerFromTheRound() {
        Round round = threeSeats();

        round.apply(0, BET);
        round.apply(1, FOLD);
        round.apply(2, CALL);

        assertTrue(round.isClosed());
    }

    @Test
    void droppingOutThePlayerWhoseTurnItIsPassesTheTurn() {
        Round round = threeSeats();
        round.apply(0, CHECK);

        round.dropOut(1);

        assertEquals(2, round.currentSeat());
    }

    @Test
    void droppingOutAWaitingPlayerCanCloseTheRound() {
        Round round = threeSeats();
        round.apply(0, CHECK);
        round.apply(1, CHECK);

        round.dropOut(2);

        assertTrue(round.isClosed());
    }
}
