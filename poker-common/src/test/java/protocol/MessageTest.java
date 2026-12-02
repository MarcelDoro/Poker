package protocol;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P-T5: the grammar of a line, without sockets and without any game. */
class MessageTest {

    /** Parses a line and returns the error code, failing if the line was accepted. */
    static ErrorCode codeOf(String line) {
        return assertThrows(ProtocolException.class, () -> Message.parse(line)).code();
    }

    private static Map<String, String> map(String... keyValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    // -------------------------------------------------------- Parse, encode

    @Test
    void parsesAllFieldsAndKeepsTheOrderOfParameters() {
        Message message = Message.parse("g1 p2 DRAW CARDS=0,2 EXTRA=x");

        assertEquals("g1", message.game());
        assertEquals("p2", message.player());
        assertEquals("DRAW", message.action());
        assertEquals("0,2", message.param("CARDS"));
        assertEquals("x", message.param("EXTRA"));
        assertEquals("[CARDS, EXTRA]", message.params().keySet().toString());
    }

    @Test
    void aMissingParameterIsNullAndHasIsFalse() {
        Message message = Message.parse("g1 p1 BET");

        assertEquals(null, message.param("TO"));
        assertFalse(message.has("TO"));
        assertTrue(Message.parse("g1 p1 DRAW CARDS=-").has("CARDS"));
    }

    @Test
    void theDashStandsForNoId() {
        Message message = Message.parse("- - HELLO VERSION=1");

        assertEquals("-", message.game());
        assertEquals("-", message.player());
    }

    @Test
    void encodesToOneLineWithoutTheLineEnding() {
        Message message = new Message("g1", "-", "TURN", map("PLAYER", "p1", "PHASE", "BET1", "TO_CALL", "5"));

        assertEquals("g1 - TURN PLAYER=p1 PHASE=BET1 TO_CALL=5", message.encode());
    }

    @Test
    void goodLinesSurviveARoundTrip() {
        String[] lines = {
                "- - HELLO VERSION=1",
                "- - CREATE NAME=Ala PLAYERS=3",
                "g1 - JOIN NAME=Jan",
                "g1 p1 BET",
                "g12 p3 DRAW CARDS=0,2",
                "g1 p2 DRAW CARDS=-",
                "g1 p2 HAND CARDS=AS,TD,7H,7C,2S",
                "g1 - END REASON=NORMAL",
                "g1 p2 ERR CODE=OUT_OF_TURN",
                "g1 p1 NAME_ONLY",
                "- - JOIN NAME=Zażółć"
        };
        for (String line : lines) {
            assertEquals(line, Message.parse(line).encode(), line);
        }
    }

    // ----------------------------------------------------- Syntax problems

    @Test
    void emptyAndMalformedStructureIsBadSyntax() {
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf(""));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf(" g1 p1 BET"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1  p1 BET"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 BET "));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf(null));
    }

    @Test
    void tabsLineEndingsAndOtherWhitespaceAreBadSyntax() {
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1\tp1 BET"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 BET\r"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 BET\n"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 JOIN NAME=A B"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 JOIN NAME=A\u0000B"));
    }

    @Test
    void aParameterThatIsNotKeyEqualsValueIsBadSyntax() {
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 BET 10"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 BET =10"));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 BET TO="));
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 BET TO=1=2"));
    }

    // ------------------------------------------------------------ Ids

    @Test
    void malformedIdsAreBadId() {
        assertEquals(ErrorCode.BAD_ID, codeOf("x1 p1 BET"));
        assertEquals(ErrorCode.BAD_ID, codeOf("g p1 BET"));
        assertEquals(ErrorCode.BAD_ID, codeOf("G1 p1 BET"));
        assertEquals(ErrorCode.BAD_ID, codeOf("p1 p1 BET"));     // a game id must start with g
        assertEquals(ErrorCode.BAD_ID, codeOf("g1 g1 BET"));     // a player id must start with p
        assertEquals(ErrorCode.BAD_ID, codeOf("g1 p BET"));
        assertEquals(ErrorCode.BAD_ID, codeOf("g1 p-1 BET"));
        assertEquals(ErrorCode.BAD_ID, codeOf("g1 p1x BET"));
        assertEquals(ErrorCode.BAD_ID, codeOf("g1234567890 p1 BET")); // more than 9 digits
    }

    // ------------------------------------------------- Actions, parameters

    @Test
    void anActionThatIsNotUpperCaseLettersIsUnknown() {
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 bet"));
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 Bet"));
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 B3T"));
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 BET!"));
    }

    @Test
    void aKeyThatIsNotUpperCaseLettersIsAnUnknownParameter() {
        assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("g1 p1 JOIN name=Ala"));
        assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("g1 p1 JOIN N4ME=Ala"));
    }

    @Test
    void aRepeatedParameterIsRejected() {
        assertEquals(ErrorCode.DUPLICATE_PARAMETER, codeOf("g1 - JOIN NAME=Ala NAME=Jan"));
        assertEquals(ErrorCode.DUPLICATE_PARAMETER, codeOf("g1 - JOIN NAME=Ala NAME=Ala"));
    }

    // ------------------------------------------------------------ Length

    @Test
    void theLimitIsTwoHundredBytesNotCharacters() {
        String prefix = "g1 p1 X K=";                          // 10 bytes
        assertEquals(200, (prefix + "a".repeat(190)).length());
        Message.parse(prefix + "a".repeat(190));               // exactly 200 bytes is fine

        assertEquals(ErrorCode.LINE_TOO_LONG, codeOf(prefix + "a".repeat(191)));
        // 96 two-byte characters are 192 bytes, so the line has 202 bytes but only 106 characters
        assertEquals(ErrorCode.LINE_TOO_LONG, codeOf(prefix + "ż".repeat(96)));
        Message.parse(prefix + "ż".repeat(95));                // 200 bytes
    }

    // ------------------------------------------------------ Constructing

    @Test
    void aMessageCannotBeBuiltWithGrammarViolations() {
        assertThrows(IllegalArgumentException.class, () -> new Message("x", "-", "BET", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new Message("g1", "x", "BET", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new Message("g1", "p1", "bet", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new Message("g1", "p1", "BET", map("to", "1")));
        assertThrows(IllegalArgumentException.class, () -> new Message("g1", "p1", "BET", map("TO", "a b")));
        assertThrows(IllegalArgumentException.class, () -> new Message("g1", "p1", "BET", map("TO", "a=b")));
        assertThrows(IllegalArgumentException.class, () -> new Message("g1", "p1", "BET", map("TO", "")));
        assertThrows(IllegalArgumentException.class,
                () -> new Message("g1", "p1", "BET", map("TO", "a".repeat(200))));
    }

    @Test
    void theParametersAreCopiedAndCannotBeChanged() {
        Map<String, String> original = map("CARDS", "1");
        Message message = new Message("g1", "p1", "DRAW", original);

        original.put("CARDS", "2");
        original.put("EXTRA", "x");

        assertEquals("1", message.param("CARDS"));
        assertFalse(message.has("EXTRA"));
        assertThrows(UnsupportedOperationException.class, () -> message.params().put("X", "1"));
    }

    @Test
    void equalMessagesAreEqual() {
        assertEquals(Message.parse("g1 p1 DRAW CARDS=1"), Message.parse("g1 p1 DRAW CARDS=1"));
        assertEquals(Message.parse("g1 p1 DRAW CARDS=1").hashCode(), Message.parse("g1 p1 DRAW CARDS=1").hashCode());
        assertFalse(Message.parse("g1 p1 DRAW CARDS=1").equals(Message.parse("g1 p1 DRAW CARDS=2")));
    }
}
