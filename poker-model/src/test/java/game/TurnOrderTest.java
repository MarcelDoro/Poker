package game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TurnOrderTest {

    private static TurnOrder threeSeats() {
        return new TurnOrder(new boolean[]{true, true, true});
    }

    @Test
    void startsAtTheFirstSeatThatIsIn() {
        assertEquals(0, threeSeats().current());
        assertEquals(1, new TurnOrder(new boolean[]{false, true, true}).current());
    }

    @Test
    void everySeatGetsOneTurnInSeatOrderAndThenTheOrderIsFinished() {
        TurnOrder order = threeSeats();

        order.finishTurn();
        assertEquals(1, order.current());
        order.finishTurn();
        assertEquals(2, order.current());
        assertFalse(order.isFinished());
        order.finishTurn();

        assertTrue(order.isFinished());
        assertEquals(-1, order.current());
        assertThrows(IllegalStateException.class, order::finishTurn);
    }

    @Test
    void seatsThatAreNotInAreSkipped() {
        TurnOrder order = new TurnOrder(new boolean[]{true, false, true});

        order.finishTurn();

        assertEquals(2, order.current());
    }

    @Test
    void removingTheCurrentSeatPassesTheTurnOn() {
        TurnOrder order = threeSeats();
        order.finishTurn();

        order.remove(1);

        assertEquals(2, order.current());
        assertFalse(order.isIn(1));
        assertEquals(2, order.inCount());
    }

    @Test
    void removingAWaitingSeatDoesNotChangeTheTurn() {
        TurnOrder order = threeSeats();

        order.remove(2);

        assertEquals(0, order.current());
        assertEquals(2, order.inCount());
    }

    @Test
    void removingTheLastSeatThatHasNotMovedFinishesTheOrder() {
        TurnOrder order = threeSeats();
        order.finishTurn();
        order.finishTurn();

        order.remove(2);

        assertTrue(order.isFinished());
    }

    @Test
    void everyoneActsAgainGivesEverySeatAnotherTurn() {
        TurnOrder order = threeSeats();
        order.finishTurn();                // seat 0 has moved, seat 1 is current

        order.everyoneActsAgain();
        order.finishTurn();                // seat 1 moves, seat 0 and 2 must move again

        assertEquals(2, order.current());
        order.finishTurn();
        assertEquals(0, order.current());
        order.finishTurn();
        assertTrue(order.isFinished());
    }
}
