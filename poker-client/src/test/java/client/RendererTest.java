package client;

import org.junit.jupiter.api.Test;
import protocol.Message;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RendererTest {

    private final ClientState state = new ClientState();
    private final Renderer renderer = new Renderer(state);

    private List<String> show(String line) {
        return renderer.render(Message.parse(line));
    }

    private void seatAsAliceInAGameOfTwo() {
        show("g1 p1 WELCOME GAME=g1 PLAYER=p1");
        show("g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
        show("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
    }

    @Test
    void welcomeSeatsTheClient() {
        List<String> lines = show("g1 p2 WELCOME GAME=g1 PLAYER=p2");
        assertTrue(state.isSeated());
        assertEquals("g1", state.game());
        assertEquals("p2", state.player());
        assertTrue(lines.get(0).contains("game g1"), lines.toString());
    }

    @Test
    void joinedPlayersAreNamedAndOwnNameIsMarked() {
        show("g1 p1 WELCOME GAME=g1 PLAYER=p1");
        assertEquals(List.of("Alice (you) joined as p1."), show("g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice"));
        assertEquals(List.of("Bob joined as p2."), show("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob"));
        assertEquals(List.of("Bob left the game."), show("g1 - PLAYER_LEFT PLAYER=p2"));
    }

    @Test
    void handIsNumberedFromOneBecauseDrawUsesThoseNumbers() {
        seatAsAliceInAGameOfTwo();
        assertEquals(List.of("Your hand: [1] AS  [2] AH  [3] 7D  [4] 4C  [5] 2S"),
                show("g1 p1 HAND CARDS=AS,AH,7D,4C,2S"));
    }

    @Test
    void turnTellsWhatTheOwnPlayerMayDo() {
        seatAsAliceInAGameOfTwo();
        assertEquals(">>> Your turn (betting round 1): check, bet or fold.",
                show("g1 - TURN PLAYER=p1 PHASE=BET1 TO_CALL=0").get(0));
        assertEquals(">>> Your turn (betting round 2). To stay in add 5 chips: call, raise or fold.",
                show("g1 - TURN PLAYER=p1 PHASE=BET2 TO_CALL=5").get(0));
        assertTrue(show("g1 - TURN PLAYER=p1 PHASE=DRAW TO_CALL=0").get(0).contains("draw <numbers 1-5>"));
        assertEquals("Waiting for Bob (betting round 1)...",
                show("g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=0").get(0));
    }

    @Test
    void movesDrawsAndPhasesAreAnnounced() {
        seatAsAliceInAGameOfTwo();
        assertEquals(List.of("Bob called. Pot: 12"), show("g1 - MOVED PLAYER=p2 MOVE=CALL POT=12"));
        assertEquals(List.of("Alice folded. Pot: 12"), show("g1 - MOVED PLAYER=p1 MOVE=FOLD POT=12"));
        assertEquals(List.of("Bob exchanged 3 card(s)."), show("g1 - DREW PLAYER=p2 COUNT=3"));
        assertEquals(List.of("--- Draw ---"), show("g1 - PHASE NAME=DRAW"));
    }

    @Test
    void startedLearnsTheNamesAndShowdownAndPayoutUseThem() {
        show("g1 p1 WELCOME GAME=g1 PLAYER=p1");
        assertEquals(List.of("The game has started. Players: Alice, Bob. Ante: 1."),
                show("g1 - STARTED PLAYERS=p1:Alice,p2:Bob ANTE=1"));
        assertEquals(List.of("Bob shows KS KH 9D KD 2H (three of a kind)"),
                show("g1 - SHOWDOWN PLAYER=p2 CARDS=KS,KH,9D,KD,2H CATEGORY=THREE_OF_A_KIND"));
        assertEquals(List.of("Winner: Alice +22. Chips: Alice 111, Bob 89"),
                show("g1 - PAYOUT WINNERS=p1:22 STACKS=p1:111,p2:89"));
    }

    @Test
    void endTellsTheReasonAndFreesTheSeat() {
        seatAsAliceInAGameOfTwo();
        assertTrue(show("g1 - END REASON=DISCONNECT").get(0).contains("a player disconnected"));
        assertFalse(state.isSeated());
        show("g2 p1 WELCOME GAME=g2 PLAYER=p1");
        assertTrue(show("g2 - END REASON=FOLDS").get(0).contains("everybody else folded"));
        show("g3 p1 WELCOME GAME=g3 PLAYER=p1");
        assertEquals("Game over. You can create or join another game.", show("g3 - END REASON=NORMAL").get(0));
    }

    @Test
    void leaveConfirmationFreesTheSeatAndOtherConfirmationsAreSilent() {
        seatAsAliceInAGameOfTwo();
        assertEquals(List.of(), show("g1 p1 OK ACTION=BET"));
        assertEquals(List.of(), show("- - OK ACTION=HELLO"));
        assertTrue(state.isSeated());
        assertTrue(show("g1 p1 OK ACTION=LEAVE").get(0).contains("You left the game"));
        assertFalse(state.isSeated());
    }

    @Test
    void errorsAreExplainedAndUnknownCodesAreShownAsTheyAre() {
        assertEquals(List.of("Refused: it is not your turn"), show("g1 p2 ERR CODE=OUT_OF_TURN"));
        assertEquals(List.of("Refused: there is no such game"), show("- - ERR CODE=GAME_NOT_FOUND"));
        assertEquals(List.of("Refused: SOMETHING_NEW"), show("- - ERR CODE=SOMETHING_NEW"));
    }

    @Test
    void statusShowsOwnHandAndNamesTheOthers() {
        seatAsAliceInAGameOfTwo();
        List<String> lines = show("g1 p1 STATUS PHASE=BET1 POT=7 TURN=p2 STACKS=p1:94,p2:99 FOLDED=- CARDS=AS,AH,7D,4C,2S");
        assertEquals("Status: betting round 1, pot 7, turn: Bob", lines.get(0));
        assertEquals("Chips: Alice 94, Bob 99", lines.get(1));
        assertEquals("Your hand: [1] AS  [2] AH  [3] 7D  [4] 4C  [5] 2S", lines.get(2));
        assertEquals(3, lines.size());

        List<String> withFolded = show("g1 p1 STATUS PHASE=DRAW POT=7 TURN=- STACKS=p1:94,p2:99 FOLDED=p2");
        assertTrue(withFolded.contains("Folded: Bob"), withFolded.toString());
        assertTrue(withFolded.get(0).endsWith("turn: nobody"), withFolded.toString());
    }
}
