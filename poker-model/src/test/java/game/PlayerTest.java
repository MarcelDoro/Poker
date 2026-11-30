package game;

import exceptions.InsufficientChipsException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerTest {

    @Test
    void payingAndReceivingChangesChips() {
        Player player = new Player(0, "Alice", 100);

        player.pay(30);
        assertEquals(70, player.chips());
        player.receive(5);
        assertEquals(75, player.chips());
    }

    @Test
    void payingMoreThanOwnedIsRejectedAndChangesNothing() {
        Player player = new Player(0, "Alice", 10);

        assertThrows(InsufficientChipsException.class, () -> player.pay(11));
        assertEquals(10, player.chips());
    }

    @Test
    void negativeAmountsAreRejected() {
        Player player = new Player(0, "Alice", 10);

        assertThrows(IllegalArgumentException.class, () -> player.pay(-1));
        assertThrows(IllegalArgumentException.class, () -> player.receive(-1));
        assertEquals(10, player.chips());
    }

    @Test
    void foldingMarksThePlayer() {
        Player player = new Player(0, "Alice", 10);

        assertFalse(player.folded());
        player.fold();
        assertTrue(player.folded());
    }
}
