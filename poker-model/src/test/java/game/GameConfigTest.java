package game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameConfigTest {

    @Test
    void defaultsMatchTheDocumentedRules() {
        GameConfig config = GameConfig.defaults(3);

        assertEquals(3, config.players());
        assertEquals(1, config.ante());
        assertEquals(5, config.betSize());
        assertEquals(2, config.maxRaises());
        assertEquals(100, config.startingChips());
        assertEquals(3, config.maxDraw());
    }

    @Test
    void playerCountMustBeBetweenTwoAndFour() {
        assertThrows(IllegalArgumentException.class, () -> GameConfig.defaults(1));
        assertThrows(IllegalArgumentException.class, () -> GameConfig.defaults(5));
        GameConfig.defaults(2);
        GameConfig.defaults(4);
    }

    @Test
    void anteAndBetSizeMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new GameConfig(2, 0, 5, 2, 100, 3));
        assertThrows(IllegalArgumentException.class, () -> new GameConfig(2, 1, 0, 2, 100, 3));
    }

    @Test
    void raiseCountMustNotBeNegative() {
        assertThrows(IllegalArgumentException.class, () -> new GameConfig(2, 1, 5, -1, 100, 3));
    }

    @Test
    void maxDrawMustBeBetweenZeroAndFive() {
        assertThrows(IllegalArgumentException.class, () -> new GameConfig(2, 1, 5, 2, 100, -1));
        assertThrows(IllegalArgumentException.class, () -> new GameConfig(2, 1, 5, 2, 100, 6));
        new GameConfig(2, 1, 5, 2, 100, 0);
        new GameConfig(2, 1, 5, 2, 100, 5);
    }

    @Test
    void startingChipsMustCoverTheWorstCaseBecauseThereIsNoAllIn() {
        // ante 1 + 2 rounds x (1 bet + 2 raises) x 5 = 31
        assertEquals(31, GameConfig.requiredChips(1, 5, 2));
        new GameConfig(2, 1, 5, 2, 31, 3);
        assertThrows(IllegalArgumentException.class, () -> new GameConfig(2, 1, 5, 2, 30, 3));
    }
}
