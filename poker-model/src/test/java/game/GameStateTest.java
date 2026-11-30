package game;

import exceptions.InvalidMoveException;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameStateTest {

    private static GameState twoPlayers() {
        GameState state = new GameState();
        state.addPlayer("Alice", 100);
        state.addPlayer("Bob", 100);
        return state;
    }

    @Test
    void startsInTheLobbyWithAnEmptyPot() {
        GameState state = new GameState();

        assertEquals(Phase.LOBBY, state.phase());
        assertEquals(List.of(Phase.LOBBY), state.history());
        assertEquals(0, state.pot());
        assertEquals(0, state.playerCount());
    }

    @Test
    void phaseChangesAreRecordedInOrder() {
        GameState state = new GameState();

        state.enter(Phase.ANTE);
        state.enter(Phase.DEAL);

        assertEquals(Phase.DEAL, state.phase());
        assertEquals(List.of(Phase.LOBBY, Phase.ANTE, Phase.DEAL), state.history());
    }

    @Test
    void playerIdsAreNeverReusedEvenWhenSomeoneLeaves() {
        GameState state = twoPlayers();

        state.removePlayer(0);
        Player carol = state.addPlayer("Carol", 100);

        assertEquals(2, carol.id());
        assertEquals(0, state.seatOf(1));      // Bob moved to seat 0
        assertEquals(1, state.seatOf(2));
    }

    @Test
    void unknownPlayerIdIsRejected() {
        assertThrows(InvalidMoveException.class, () -> twoPlayers().seatOf(42));
    }

    @Test
    void collectingMovesChipsFromThePlayerToThePotWithoutChangingTheTotal() {
        GameState state = twoPlayers();

        state.collect(state.player(0), 30);

        assertEquals(70, state.player(0).chips());
        assertEquals(30, state.pot());
        assertEquals(200, state.totalChips());
    }

    @Test
    void payingOutEmptiesThePotAndKeepsTheTotal() {
        GameState state = twoPlayers();
        state.collect(state.player(0), 30);
        state.collect(state.player(1), 11);
        Map<Integer, Integer> winnings = new LinkedHashMap<>();
        winnings.put(0, 21);
        winnings.put(1, 20);

        state.payOut(winnings);

        assertEquals(0, state.pot());
        assertEquals(91, state.player(0).chips());
        assertEquals(109, state.player(1).chips());
        assertEquals(200, state.totalChips());
        assertEquals(winnings, state.payouts());
    }

    @Test
    void payoutThatDoesNotMatchThePotIsRejectedAndPaysNothing() {
        GameState state = twoPlayers();
        state.collect(state.player(0), 10);

        assertThrows(IllegalStateException.class, () -> state.payOut(Map.of(0, 11)));

        assertEquals(10, state.pot());
        assertEquals(90, state.player(0).chips());
    }

    @Test
    void foldedPlayersAreNotActive() {
        GameState state = twoPlayers();
        state.addPlayer("Carol", 100);

        state.player(1).fold();

        assertEquals(2, state.activeCount());
        assertArrayEquals(new boolean[]{true, false, true}, state.seatsIn());
        state.player(0).fold();
        assertEquals(2, state.lastActive().id());
    }
}
