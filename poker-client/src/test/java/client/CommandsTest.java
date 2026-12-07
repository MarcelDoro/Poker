package client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandsTest {

    private static ClientState seatedAs(String game, String player) {
        ClientState state = new ClientState();
        state.seated(game, player);
        return state;
    }

    private static Commands.Outcome type(String input, ClientState state) {
        return Commands.translate(input, state);
    }

    @Test
    void createAndJoinBuildLinesBeforeAnySeat() {
        ClientState nobody = new ClientState();
        assertEquals("- - CREATE NAME=Alice", type("create Alice", nobody).text());
        assertEquals("- - CREATE NAME=Alice PLAYERS=3", type("create Alice 3", nobody).text());
        assertEquals("g1 - JOIN NAME=Bob", type("join g1 Bob", nobody).text());
        assertEquals("g7 - JOIN NAME=Bob", type("join 7 Bob", nobody).text());
        assertEquals(Commands.Outcome.Kind.SEND, type("create Alice", nobody).kind());
    }

    @Test
    void commandsGetTheIdsOfTheSeat() {
        ClientState state = seatedAs("g2", "p3");
        assertEquals("g2 p3 BET", type("bet", state).text());
        assertEquals("g2 p3 CHECK", type("CHECK", state).text());
        assertEquals("g2 p3 CALL", type("call", state).text());
        assertEquals("g2 p3 RAISE", type("raise", state).text());
        assertEquals("g2 p3 FOLD", type("fold", state).text());
        assertEquals("g2 p3 START", type("start", state).text());
        assertEquals("g2 p3 STATUS", type("status", state).text());
        assertEquals("g2 p3 LEAVE", type("leave", state).text());
    }

    @Test
    void commandsThatNeedASeatAreRefusedLocallyBeforeJoining() {
        ClientState nobody = new ClientState();
        for (String command : new String[] {"bet", "fold", "start", "status", "draw 1"}) {
            Commands.Outcome outcome = type(command, nobody);
            assertEquals(Commands.Outcome.Kind.SHOW, outcome.kind(), command);
            assertTrue(outcome.text().contains("not in a game"), outcome.text());
        }
    }

    @Test
    void drawNumbersOneToFiveBecomeProtocolIndicesZeroToFour() {
        ClientState state = seatedAs("g1", "p1");
        assertEquals("g1 p1 DRAW CARDS=0,2,4", type("draw 1 3 5", state).text());
        assertEquals("g1 p1 DRAW CARDS=1", type("draw 2", state).text());
        assertEquals("g1 p1 DRAW CARDS=-", type("draw none", state).text());
        assertEquals("g1 p1 DRAW CARDS=-", type("draw -", state).text());
    }

    @Test
    void badDrawInputIsExplainedAndNothingIsSent() {
        ClientState state = seatedAs("g1", "p1");
        for (String command : new String[] {"draw", "draw 0", "draw 6", "draw x", "draw 1 two"}) {
            assertEquals(Commands.Outcome.Kind.SHOW, type(command, state).kind(), command);
        }
        // duplicates are well-formed syntax; the server rejects them (ILLEGAL_DRAW)
        assertEquals("g1 p1 DRAW CARDS=0,0", type("draw 1 1", state).text());
    }

    @Test
    void syntaxErrorsAreCaughtByTheClientToo() {
        ClientState nobody = new ClientState();
        assertEquals(Commands.Outcome.Kind.SHOW, type("create", nobody).kind());
        assertEquals(Commands.Outcome.Kind.SHOW, type("create Alice x", nobody).kind());
        assertEquals(Commands.Outcome.Kind.SHOW, type("create Alice 9", nobody).kind());
        assertEquals(Commands.Outcome.Kind.SHOW, type("create bad;name", nobody).kind());
        assertEquals(Commands.Outcome.Kind.SHOW, type("join g1", nobody).kind());
        assertEquals(Commands.Outcome.Kind.SHOW, type("bet now", seatedAs("g1", "p1")).kind());
    }

    @Test
    void quitHelpUnknownAndEmpty() {
        ClientState nobody = new ClientState();
        assertEquals(Commands.Outcome.Kind.QUIT, type("quit", nobody).kind());
        assertEquals("- - QUIT", type("exit", nobody).text());
        assertEquals(Commands.HELP, type("help", nobody).text());
        assertTrue(type("dance", nobody).text().contains("Unknown command"));
        assertEquals(Commands.Outcome.Kind.NOTHING, type("   ", nobody).kind());
        assertEquals(Commands.Outcome.Kind.NOTHING, type("", nobody).kind());
    }
}
