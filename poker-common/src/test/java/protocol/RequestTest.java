package protocol;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * P-T5: client commands. Only syntax and types are checked here; nothing in this class knows a game, a phase or
 * whose turn it is.
 */
class RequestTest {

    private static ErrorCode codeOf(String line) {
        return assertThrows(ProtocolException.class, () -> Request.parse(line)).code();
    }

    // ------------------------------------------------------ Every action

    @Test
    void helloCarriesTheVersion() {
        Request request = Request.parse("- - HELLO VERSION=1");

        assertEquals(ClientAction.HELLO, request.action());
        assertEquals(1, request.version());
    }

    @Test
    void createHasANameAndAnOptionalNumberOfPlayers() {
        Request full = Request.parse("- - CREATE NAME=Ala PLAYERS=3");
        Request noPlayers = Request.parse("- - CREATE NAME=Ala");

        assertEquals("Ala", full.name());
        assertEquals(3, full.players(2));
        assertEquals(4, noPlayers.players(4));   // the server's default applies
    }

    @Test
    void joinNamesTheGameInTheGameField() {
        Request request = Request.parse("g1 - JOIN NAME=Jan");

        assertEquals(ClientAction.JOIN, request.action());
        assertEquals("g1", request.game());
        assertEquals("-", request.player());
        assertEquals("Jan", request.name());
    }

    @Test
    void commandsWithoutParametersAreAccepted() {
        for (ClientAction action : List.of(ClientAction.START, ClientAction.CHECK, ClientAction.BET,
                ClientAction.CALL, ClientAction.RAISE, ClientAction.FOLD, ClientAction.STATUS,
                ClientAction.LEAVE)) {
            Request request = Request.parse("g1 p2 " + action);

            assertEquals(action, request.action());
            assertEquals("g1", request.game());
            assertEquals("p2", request.player());
            assertEquals(Map.of(), request.params());
        }
    }

    @Test
    void quitIsAcceptedWithOrWithoutIds() {
        assertEquals(ClientAction.QUIT, Request.parse("- - QUIT").action());
        assertEquals(ClientAction.QUIT, Request.parse("g1 - QUIT").action());
        assertEquals(ClientAction.QUIT, Request.parse("g1 p1 QUIT").action());
    }

    @Test
    void drawListsTheCardPositions() {
        assertEquals(List.of(0, 2), Request.parse("g1 p1 DRAW CARDS=0,2").drawIndices());
        assertEquals(List.of(4), Request.parse("g1 p1 DRAW CARDS=4").drawIndices());
        assertEquals(List.of(3, 1, 2), Request.parse("g1 p1 DRAW CARDS=3,1,2").drawIndices());
    }

    @Test
    void drawWithZeroCardsMeansKeepTheHand() {
        Request request = Request.parse("g1 p1 DRAW CARDS=-");

        assertEquals(List.of(), request.drawIndices());
    }

    // ------------------------------------------------------ Unknown action

    @Test
    void anUnknownActionIsRejected() {
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 SHOUT"));
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 bet"));
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 hello"));
    }

    @Test
    void messagesOnlyTheServerSendsAreNotClientActions() {
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 WELCOME GAME=g1 PLAYER=p1"));
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 OK ACTION=BET"));
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 - TURN PLAYER=p1"));
        assertEquals(ErrorCode.UNKNOWN_ACTION, codeOf("g1 p1 HAND CARDS=AS,TD,7H,7C,2S"));
    }

    // ----------------------------------------------------- Missing fields

    @Test
    void aMissingRequiredParameterIsRejected() {
        assertEquals(ErrorCode.MISSING_PARAMETER, codeOf("- - HELLO"));
        assertEquals(ErrorCode.MISSING_PARAMETER, codeOf("- - CREATE PLAYERS=3"));
        assertEquals(ErrorCode.MISSING_PARAMETER, codeOf("g1 - JOIN"));
        assertEquals(ErrorCode.MISSING_PARAMETER, codeOf("g1 p1 DRAW"));
    }

    @Test
    void aParameterOfTheWrongActionIsUnknown() {
        assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("- - HELLO VERSION=1 NAME=Ala"));
        assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("g1 p1 DRAW NAME=Ala CARDS=1"));
        assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("g1 p1 DRAW CARDS=1 EXTRA=1"));
    }

    @Test
    void commandsWithoutParametersRejectAnyParameter() {
        for (ClientAction action : List.of(ClientAction.START, ClientAction.CHECK, ClientAction.BET,
                ClientAction.CALL, ClientAction.RAISE, ClientAction.FOLD, ClientAction.STATUS,
                ClientAction.LEAVE, ClientAction.QUIT)) {
            assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("g1 p1 " + action + " TO=10"), action.name());
        }
    }

    @Test
    void anAmountIsNotPartOfTheFixedLimitBetting() {
        assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("g1 p1 BET TO=10"));
        assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("g1 p1 RAISE TO=20"));
        assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("g1 p1 CALL AMOUNT=5"));
    }

    @Test
    void anExtraParameterIsReportedBeforeAMissingOne() {
        assertEquals(ErrorCode.UNKNOWN_PARAMETER, codeOf("g1 p1 DRAW EXTRA=1"));
    }

    @Test
    void aRepeatedParameterIsRejectedForACommand() {
        assertEquals(ErrorCode.DUPLICATE_PARAMETER, codeOf("- - HELLO VERSION=1 VERSION=2"));
        assertEquals(ErrorCode.DUPLICATE_PARAMETER, codeOf("g1 p1 DRAW CARDS=1 CARDS=2"));
    }

    // ------------------------------------------------------------- Ids

    @Test
    void idsMustFitTheAction() {
        assertEquals(ErrorCode.BAD_ID, codeOf("g1 - HELLO VERSION=1"));
        assertEquals(ErrorCode.BAD_ID, codeOf("- p1 HELLO VERSION=1"));
        assertEquals(ErrorCode.BAD_ID, codeOf("g1 p1 CREATE NAME=Ala"));
        assertEquals(ErrorCode.BAD_ID, codeOf("- - JOIN NAME=Jan"));       // the game id is needed
        assertEquals(ErrorCode.BAD_ID, codeOf("g1 p1 JOIN NAME=Jan"));     // the player id is not assigned yet
        assertEquals(ErrorCode.BAD_ID, codeOf("- - BET"));
        assertEquals(ErrorCode.BAD_ID, codeOf("g1 - BET"));
        assertEquals(ErrorCode.BAD_ID, codeOf("- p1 BET"));
        assertEquals(ErrorCode.BAD_ID, codeOf("- - DRAW CARDS=1"));
        assertEquals(ErrorCode.BAD_ID, codeOf("x1 p1 BET"));
    }

    // ---------------------------------------------------------- Values

    @Test
    void theVersionMustBeAPositiveNumber() {
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - HELLO VERSION=abc"));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - HELLO VERSION=0"));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - HELLO VERSION=-1"));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - HELLO VERSION=1.5"));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - HELLO VERSION=01"));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - HELLO VERSION=+1"));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - HELLO VERSION=99999999999"));
    }

    @Test
    void thePlayerCountMustBeTwoToFour() {
        for (String players : List.of("2", "3", "4")) {
            assertEquals(Integer.parseInt(players),
                    Request.parse("- - CREATE NAME=Ala PLAYERS=" + players).players(2));
        }
        for (String players : List.of("0", "1", "5", "10", "-2", "x", "3.0", "03")) {
            assertEquals(ErrorCode.BAD_VALUE, codeOf("- - CREATE NAME=Ala PLAYERS=" + players), players);
        }
    }

    @Test
    void aNameHasOneToTwentyLettersDigitsUnderscoresOrDashes() {
        assertEquals("Ala", Request.parse("- - CREATE NAME=Ala").name());
        assertEquals("Zażółć", Request.parse("- - CREATE NAME=Zażółć").name());
        assertEquals("Jan_K-2", Request.parse("- - CREATE NAME=Jan_K-2").name());
        assertEquals("a".repeat(20), Request.parse("- - CREATE NAME=" + "a".repeat(20)).name());
        assertEquals("ż".repeat(20), Request.parse("- - CREATE NAME=" + "ż".repeat(20)).name());

        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - CREATE NAME=" + "a".repeat(21)));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - CREATE NAME=" + "ż".repeat(21)));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - CREATE NAME=Ala!"));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("- - CREATE NAME=A,B"));
        assertEquals(ErrorCode.BAD_VALUE, codeOf("g1 - JOIN NAME=Jan:2"));
    }

    @Test
    void aNameWithASpaceIsNotAValidParameter() {
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("- - CREATE NAME=Ala Kot"));  // "Kot" is not KEY=VALUE
    }

    @Test
    void cardPositionsMustBeNumbersSeparatedByCommas() {
        for (String cards : List.of("a", "1,a", "1,,2", "1,", ",1", "-,1", "1,-", "-1", "1;2", "1.5", "01", "x,y")) {
            assertEquals(ErrorCode.BAD_VALUE, codeOf("g1 p1 DRAW CARDS=" + cards), cards);
        }
        assertEquals(ErrorCode.BAD_SYNTAX, codeOf("g1 p1 DRAW CARDS="));
    }

    @Test
    void duplicateAndOutOfRangePositionsAreLeftToTheEngine() {
        // The parser checks the form only. The game engine rejects these as an illegal draw.
        assertEquals(List.of(1, 1), Request.parse("g1 p1 DRAW CARDS=1,1").drawIndices());
        assertEquals(List.of(9), Request.parse("g1 p1 DRAW CARDS=9").drawIndices());
        assertEquals(List.of(0, 1, 2, 3, 4, 0), Request.parse("g1 p1 DRAW CARDS=0,1,2,3,4,0").drawIndices());
    }

    // ----------------------------------------------- Building and round trip

    @Test
    void factoriesProduceTheDocumentedLines() {
        assertEquals("- - HELLO VERSION=1", Request.hello(1).encode());
        assertEquals("- - CREATE NAME=Ala PLAYERS=3", Request.create("Ala", 3).encode());
        assertEquals("- - CREATE NAME=Ala", Request.create("Ala", null).encode());
        assertEquals("g1 - JOIN NAME=Jan", Request.join("g1", "Jan").encode());
        assertEquals("g1 p2 BET", Request.command(ClientAction.BET, "g1", "p2").encode());
        assertEquals("g1 p2 START", Request.command(ClientAction.START, "g1", "p2").encode());
        assertEquals("g1 p1 DRAW CARDS=0,2", Request.draw("g1", "p1", List.of(0, 2)).encode());
        assertEquals("g1 p1 DRAW CARDS=-", Request.draw("g1", "p1", List.of()).encode());
    }

    @Test
    void factoriesRejectWhatTheParserWouldReject() {
        assertEquals(ErrorCode.BAD_VALUE,
                assertThrows(ProtocolException.class, () -> Request.create("bad name", 3)).code());
        assertEquals(ErrorCode.BAD_VALUE,
                assertThrows(ProtocolException.class, () -> Request.create("Ala", 9)).code());
        assertEquals(ErrorCode.BAD_VALUE,
                assertThrows(ProtocolException.class, () -> Request.hello(0)).code());
        assertEquals(ErrorCode.MISSING_PARAMETER,
                assertThrows(ProtocolException.class, () -> Request.command(ClientAction.DRAW, "g1", "p1")).code());
        assertEquals(ErrorCode.BAD_ID,
                assertThrows(ProtocolException.class, () -> Request.command(ClientAction.BET, "-", "-")).code());
    }

    @Test
    void everyValidRequestSurvivesARoundTripThroughTheEncoder() {
        String[] lines = {
                "- - HELLO VERSION=1",
                "- - CREATE NAME=Ala PLAYERS=3",
                "- - CREATE NAME=Ala",
                "g1 - JOIN NAME=Jan",
                "g1 p1 START",
                "g1 p1 CHECK",
                "g1 p1 BET",
                "g1 p1 CALL",
                "g1 p1 RAISE",
                "g1 p1 FOLD",
                "g1 p1 DRAW CARDS=0,2",
                "g1 p1 DRAW CARDS=-",
                "g1 p1 STATUS",
                "g1 p1 LEAVE",
                "g1 p1 QUIT",
                "- - QUIT",
                "g3 p4 BET"
        };
        for (String line : lines) {
            Request request = Request.parse(line);

            assertEquals(line, request.encode(), line);
            assertEquals(request, Request.parse(request.encode()), line);
        }
    }

    @Test
    void theParametersOfARequestAreOrderedAsWritten() {
        assertEquals("- - CREATE PLAYERS=3 NAME=Ala", Request.parse("- - CREATE PLAYERS=3 NAME=Ala").encode());
    }

    @Test
    void readingAParameterTheActionDoesNotHaveIsAProgrammingError() {
        Request bet = Request.parse("g1 p1 BET");

        assertThrows(IllegalStateException.class, bet::name);
        assertThrows(IllegalStateException.class, bet::version);
        assertThrows(IllegalStateException.class, bet::drawIndices);
        assertEquals(2, bet.players(2));
    }
}
