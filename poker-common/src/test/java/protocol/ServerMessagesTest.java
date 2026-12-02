package protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P-T5: the messages the server sends, checked against literal expected text. */
class ServerMessagesTest {

    @Test
    void welcomeSeatsThePlayer() {
        assertEquals("g1 p1 WELCOME GAME=g1 PLAYER=p1", ServerMessages.welcome("g1", "p1").encode());
        assertEquals("g7 p3 WELCOME GAME=g7 PLAYER=p3", ServerMessages.welcome("g7", "p3").encode());
    }

    @Test
    void okNamesTheAcceptedAction() {
        assertEquals("g1 p1 OK ACTION=BET", ServerMessages.ok("g1", "p1", ClientAction.BET).encode());
        assertEquals("- - OK ACTION=HELLO", ServerMessages.ok("-", "-", ClientAction.HELLO).encode());
        assertEquals("g1 p2 OK ACTION=DRAW", ServerMessages.ok("g1", "p2", ClientAction.DRAW).encode());
    }

    @Test
    void errorsCarryTheCodeAndAreAddressedToTheSender() {
        assertEquals("g1 p2 ERR CODE=OUT_OF_TURN",
                ServerMessages.error("g1", "p2", ErrorCode.OUT_OF_TURN).encode());
        assertEquals("- - ERR CODE=HELLO_REQUIRED",
                ServerMessages.error("-", "-", ErrorCode.HELLO_REQUIRED).encode());
        assertEquals("g1 p1 ERR CODE=ILLEGAL_DRAW",
                ServerMessages.error("g1", "p1", ErrorCode.ILLEGAL_DRAW).encode());
    }

    @Test
    void everyErrorCodeCanBeSent() {
        for (ErrorCode code : ErrorCode.values()) {
            String line = ServerMessages.error("-", "-", code).encode();

            assertEquals("- - ERR CODE=" + code.name(), line);
            assertEquals(code.name(), Message.parse(line).param("CODE"));
        }
    }

    @Test
    void publicEventsUseTheDashAsPlayer() {
        assertEquals("g1 - TURN PLAYER=p1 PHASE=BET1 TO_CALL=0",
                ServerMessages.publicEvent("g1", "TURN", "PLAYER", "p1", "PHASE", "BET1", "TO_CALL", "0").encode());
        assertEquals("g1 - END REASON=NORMAL", ServerMessages.publicEvent("g1", "END", "REASON", "NORMAL").encode());
        assertEquals("g1 - STARTED", ServerMessages.publicEvent("g1", "STARTED").encode());
    }

    @Test
    void privateMessagesAreAddressedToOnePlayer() {
        Message hand = ServerMessages.privateMessage("g1", "p2", "HAND", "CARDS", "AS,TD,7H,7C,2S");

        assertEquals("g1 p2 HAND CARDS=AS,TD,7H,7C,2S", hand.encode());
        assertEquals("p2", hand.player());
    }

    @Test
    void aPrivateMessageNeedsARealRecipient() {
        assertThrows(IllegalArgumentException.class,
                () -> ServerMessages.privateMessage("g1", "-", "HAND", "CARDS", "AS"));
        assertThrows(IllegalArgumentException.class,
                () -> ServerMessages.privateMessage("-", "p1", "HAND", "CARDS", "AS"));
    }

    @Test
    void gamesAndPlayersMustBeRealIdsWhereTheyAreSeated() {
        assertThrows(IllegalArgumentException.class, () -> ServerMessages.welcome("-", "p1"));
        assertThrows(IllegalArgumentException.class, () -> ServerMessages.welcome("g1", "-"));
        assertThrows(IllegalArgumentException.class, () -> ServerMessages.publicEvent("-", "END", "REASON", "NORMAL"));
    }

    @Test
    void parametersMustComeInPairsWithoutDuplicates() {
        assertThrows(IllegalArgumentException.class, () -> ServerMessages.publicEvent("g1", "TURN", "PLAYER"));
        assertThrows(IllegalArgumentException.class,
                () -> ServerMessages.publicEvent("g1", "TURN", "PLAYER", "p1", "PLAYER", "p2"));
    }

    @Test
    void aValueWithASpaceIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> ServerMessages.publicEvent("g1", "PLAYER_JOINED", "NAME", "Ala Kot"));
    }

    @Test
    void theClientCanReadWhatTheServerWrites() {
        Message message = Message.parse(
                ServerMessages.publicEvent("g1", "PAYOUT", "WINNERS", "p1:22", "STACKS", "p1:111,p2:89").encode());

        assertEquals("g1", message.game());
        assertEquals("-", message.player());
        assertEquals("PAYOUT", message.action());
        assertEquals("p1:22", message.param("WINNERS"));
        assertEquals("p1:111,p2:89", message.param("STACKS"));
    }

    @Test
    void theLongestMessagesStayWithinTheLineLimit() {
        // A status of a four-player game with every field filled.
        Message status = ServerMessages.privateMessage("g12", "p3", "STATUS",
                "PHASE", "SHOWDOWN", "POT", "1000", "TURN", "p4",
                "STACKS", "p1:1000,p2:1000,p3:1000,p4:1000", "FOLDED", "p1,p2,p3", "CARDS", "10H,10D,10C,10S,AS");
        assertTrue(status.encode().getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= Message.MAX_LINE_BYTES);
    }
}
