package server;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** P-T4 / P-T6: the stage before ids exist, bad lines, the lobby, START rules and disconnects in the lobby. */
class ServerSessionTest {

    // --------------------------------------------------------- Handshake

    @Test
    void nothingExceptHelloIsAcceptedFirst() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient client = new TestClient(server)) {
                client.send("- - CREATE NAME=Ala");
                client.expect("- - ERR CODE=HELLO_REQUIRED");
                client.send("g1 - JOIN NAME=Ala");
                client.expect("- - ERR CODE=HELLO_REQUIRED");

                client.send("- - HELLO VERSION=2");
                client.expect("- - ERR CODE=UNSUPPORTED_VERSION");
                client.send("- - CREATE NAME=Ala");
                client.expect("- - ERR CODE=HELLO_REQUIRED");        // still not greeted

                client.send("- - HELLO VERSION=1");
                client.expect("- - OK ACTION=HELLO");
                client.send("- - HELLO VERSION=1");
                client.expect("- - ERR CODE=ALREADY_GREETED");
            }
        }
    }

    @Test
    void beforeJoiningOnlyCreateAndJoinAreUseful() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient client = TestClient.greeted(server)) {
                client.send("g1 p1 BET");
                client.expect("- - ERR CODE=NOT_JOINED");
                client.send("g1 p1 STATUS");
                client.expect("- - ERR CODE=NOT_JOINED");
                client.send("g1 p1 START");
                client.expect("- - ERR CODE=NOT_JOINED");
                client.send("g99 - JOIN NAME=Ala");
                client.expect("- - ERR CODE=GAME_NOT_FOUND");
            }
        }
    }

    @Test
    void badLinesGetAControlledAnswerAndTheConnectionKeepsWorking() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient client = TestClient.greeted(server)) {
                client.send("hello");
                client.expect("- - ERR CODE=BAD_SYNTAX");
                client.send("");
                client.expect("- - ERR CODE=BAD_SYNTAX");
                client.send("- - SHOUT");
                client.expect("- - ERR CODE=UNKNOWN_ACTION");
                client.send("- - create NAME=Ala");
                client.expect("- - ERR CODE=UNKNOWN_ACTION");
                client.send("- - CREATE");
                client.expect("- - ERR CODE=MISSING_PARAMETER");
                client.send("- - CREATE NAME=Ala PLAYERS=9");
                client.expect("- - ERR CODE=BAD_VALUE");
                client.send("- - CREATE NAME=Ala EXTRA=1");
                client.expect("- - ERR CODE=UNKNOWN_PARAMETER");
                client.send("- - CREATE NAME=Ala NAME=Jan");
                client.expect("- - ERR CODE=DUPLICATE_PARAMETER");
                client.send("- - JOIN NAME=Ala");
                client.expect("- - ERR CODE=BAD_ID");
                client.send("x1 - JOIN NAME=Ala");
                client.expect("- - ERR CODE=BAD_ID");

                client.send("- - CREATE NAME=Ala");               // still works
                client.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1");
            }
        }
    }

    @Test
    void aSeatedPlayerCannotCreateOrJoinAgain() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient client = TestClient.greeted(server)) {
                client.send("- - CREATE NAME=Ala");
                client.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Ala");

                client.send("- - CREATE NAME=Ala");
                client.expect("g1 p1 ERR CODE=ALREADY_JOINED");
                client.send("g1 - JOIN NAME=Ala");
                client.expect("g1 p1 ERR CODE=ALREADY_JOINED");
                client.send("- - HELLO VERSION=1");
                client.expect("g1 p1 ERR CODE=ALREADY_GREETED");
            }
        }
    }

    @Test
    void theDefaultNumberOfPlayersComesFromTheServerParameter() throws Exception {
        try (Server server = new Server(0, 3, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                alice.send("- - CREATE NAME=Alice");                    // no PLAYERS: the default, 3
                alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                bob.send("g1 - JOIN NAME=Bob");
                bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                alice.expect("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");

                alice.send("g1 p1 START");                              // two of three seats
                alice.expect("g1 p1 ERR CODE=NOT_ENOUGH_PLAYERS");
            }
        }
    }

    // ------------------------------------------------------------- Lobby

    @Test
    void startRulesAreChecked() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server);
                 TestClient cara = TestClient.greeted(server)) {
                alice.send("- - CREATE NAME=Alice PLAYERS=2");
                alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                alice.send("g1 p1 START");                              // alone
                alice.expect("g1 p1 ERR CODE=NOT_ENOUGH_PLAYERS");

                bob.send("g1 - JOIN NAME=Bob");
                bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                alice.expect("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");

                bob.send("g1 p2 START");                                // only the creator starts
                bob.expect("g1 p2 ERR CODE=NOT_AUTHORIZED");
                alice.expectSilence();

                cara.send("g1 - JOIN NAME=Cara");                       // full
                cara.expect("- - ERR CODE=GAME_FULL");

                alice.send("g1 p1 START");
                alice.expect("g1 p1 OK ACTION=START");
                alice.readUntil("TURN PLAYER=p1 PHASE=BET1");
                bob.readUntil("TURN PLAYER=p1 PHASE=BET1");

                cara.send("g1 - JOIN NAME=Cara");                       // started
                cara.expect("- - ERR CODE=WRONG_PHASE");
                alice.send("g1 p1 START");
                alice.expect("g1 p1 ERR CODE=WRONG_PHASE");
            }
        }
    }

    @Test
    void aPlayerWhoLeavesTheLobbyFreesTheSeatAndTheNextPlayerBecomesInitiator() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server);
                 TestClient cara = TestClient.greeted(server)) {
                alice.send("- - CREATE NAME=Alice PLAYERS=2");
                alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                bob.send("g1 - JOIN NAME=Bob");
                bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                alice.expect("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");

                alice.send("g1 p1 LEAVE");
                alice.expect("g1 p1 OK ACTION=LEAVE");
                bob.expect("g1 - PLAYER_LEFT PLAYER=p1");

                cara.send("g1 - JOIN NAME=Cara");                       // the freed seat; ids are never reused
                cara.expect("g1 p3 WELCOME GAME=g1 PLAYER=p3", "g1 - PLAYER_JOINED PLAYER=p3 NAME=Cara");
                bob.expect("g1 - PLAYER_JOINED PLAYER=p3 NAME=Cara");

                cara.send("g1 p3 START");
                cara.expect("g1 p3 ERR CODE=NOT_AUTHORIZED");
                bob.send("g1 p2 START");                                // Bob is the initiator now
                bob.expect("g1 p2 OK ACTION=START");

                alice.send("- - CREATE NAME=Alice");                    // Alice is free to start another game
                alice.expect("g2 p1 WELCOME GAME=g2 PLAYER=p1", "g2 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
            }
        }
    }

    @Test
    void anEmptyGameDisappears() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                alice.send("- - CREATE NAME=Alice");
                alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                alice.send("g1 p1 LEAVE");
                alice.expect("g1 p1 OK ACTION=LEAVE");

                bob.send("g1 - JOIN NAME=Bob");
                bob.expect("- - ERR CODE=GAME_NOT_FOUND");
            }
        }
    }

    @Test
    void aDroppedConnectionInTheLobbyFreesTheSeatAndTheServerKeepsWorking() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient cara = TestClient.greeted(server)) {
                TestClient bob = TestClient.greeted(server);
                alice.send("- - CREATE NAME=Alice PLAYERS=2");
                alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                bob.send("g1 - JOIN NAME=Bob");
                bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                alice.expect("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");

                bob.close();                                            // no LEAVE, the socket just closes
                alice.expect("g1 - PLAYER_LEFT PLAYER=p2");

                cara.send("g1 - JOIN NAME=Cara");
                cara.expect("g1 p3 WELCOME GAME=g1 PLAYER=p3", "g1 - PLAYER_JOINED PLAYER=p3 NAME=Cara");
            }
        }
    }

    @Test
    void quitLeavesTheGameAndClosesTheConnection() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                alice.send("- - CREATE NAME=Alice PLAYERS=2");
                alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                bob.send("g1 - JOIN NAME=Bob");
                bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                alice.expect("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");

                bob.send("g1 p2 QUIT");
                bob.expectClosed();
                alice.expect("g1 - PLAYER_LEFT PLAYER=p2");
            }
        }
    }

    // ---------------------------------------------------- Disconnect in a hand

    private static void twoPlayerHand(TestClient alice, TestClient bob) throws IOException {
        alice.send("- - CREATE NAME=Alice PLAYERS=2");
        alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
        bob.send("g1 - JOIN NAME=Bob");
        bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
        alice.expect("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
        alice.send("g1 p1 START");
        alice.readUntil("TURN PLAYER=p1 PHASE=BET1");
        bob.readUntil("TURN PLAYER=p1 PHASE=BET1");
    }

    @Test
    void whenThePlayerOnTurnDisconnectsTheOtherWinsThePot() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient bob = TestClient.greeted(server)) {
                TestClient alice = TestClient.greeted(server);
                twoPlayerHand(alice, bob);

                alice.close();                                          // it is Alice's turn

                bob.expect("g1 - PLAYER_LEFT PLAYER=p1",
                        "g1 - PAYOUT WINNERS=p2:2 STACKS=p1:99,p2:101",
                        "g1 - END REASON=DISCONNECT");
            }
        }
    }

    @Test
    void whenThePlayerNotOnTurnDisconnectsTheOtherWinsThePot() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server)) {
                TestClient bob = TestClient.greeted(server);
                twoPlayerHand(alice, bob);

                bob.close();                                            // Alice is on turn

                alice.expect("g1 - PLAYER_LEFT PLAYER=p2",
                        "g1 - PAYOUT WINNERS=p1:2 STACKS=p1:101,p2:99",
                        "g1 - END REASON=DISCONNECT");
            }
        }
    }

    @Test
    void whenThePlayerOnTurnDisconnectsInALargerGameTheTurnPassesOn() throws Exception {
        try (Server server = new Server(0, 3, Decks.aliceWins())) {
            server.start();
            try (TestClient bob = TestClient.greeted(server); TestClient cara = TestClient.greeted(server)) {
                TestClient alice = TestClient.greeted(server);
                alice.send("- - CREATE NAME=Alice");
                alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                bob.send("g1 - JOIN NAME=Bob");
                bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                cara.send("g1 - JOIN NAME=Cara");
                cara.expect("g1 p3 WELCOME GAME=g1 PLAYER=p3", "g1 - PLAYER_JOINED PLAYER=p3 NAME=Cara");
                alice.send("g1 p1 START");
                alice.readUntil("TURN PLAYER=p1 PHASE=BET1");
                bob.readUntil("TURN PLAYER=p1 PHASE=BET1");
                cara.readUntil("TURN PLAYER=p1 PHASE=BET1");

                alice.close();                                          // it is Alice's turn

                bob.expect("g1 - PLAYER_LEFT PLAYER=p1", "g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=0");
                cara.expect("g1 - PLAYER_LEFT PLAYER=p1", "g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=0");

                bob.send("g1 p2 BET");                                  // the hand goes on without Alice
                bob.expect("g1 p2 OK ACTION=BET");
                cara.readUntil("TURN PLAYER=p3 PHASE=BET1 TO_CALL=5");
                cara.send("g1 p3 FOLD");
                cara.expect("g1 p3 OK ACTION=FOLD");
                cara.expect("g1 - MOVED PLAYER=p3 MOVE=FOLD POT=8",
                        "g1 - PAYOUT WINNERS=p2:8 STACKS=p1:99,p2:102,p3:99",
                        "g1 - END REASON=DISCONNECT");
            }
        }
    }

    @Test
    void whenAPlayerNotOnTurnDisconnectsNobodyIsToldToActAgain() throws Exception {
        try (Server server = new Server(0, 3, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                TestClient cara = TestClient.greeted(server);
                alice.send("- - CREATE NAME=Alice");
                alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                bob.send("g1 - JOIN NAME=Bob");
                bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                alice.expect("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                cara.send("g1 - JOIN NAME=Cara");
                cara.readUntil("WELCOME");
                alice.expect("g1 - PLAYER_JOINED PLAYER=p3 NAME=Cara");
                bob.expect("g1 - PLAYER_JOINED PLAYER=p3 NAME=Cara");
                alice.send("g1 p1 START");
                alice.readUntil("TURN PLAYER=p1 PHASE=BET1");
                bob.readUntil("TURN PLAYER=p1 PHASE=BET1");

                cara.close();                                           // Alice is on turn, not Cara

                alice.expect("g1 - PLAYER_LEFT PLAYER=p3");             // and no new TURN: nothing changed
                bob.expect("g1 - PLAYER_LEFT PLAYER=p3");
                alice.expectSilence();
                bob.expectSilence();
            }
        }
    }

    @Test
    void aDisconnectDuringTheDrawPassesTheTurnOn() throws Exception {
        try (Server server = new Server(0, 3, Decks.aliceWins())) {
            server.start();
            try (TestClient bob = TestClient.greeted(server); TestClient cara = TestClient.greeted(server)) {
                TestClient alice = TestClient.greeted(server);
                alice.send("- - CREATE NAME=Alice");
                alice.readUntil("PLAYER_JOINED PLAYER=p1");
                bob.send("g1 - JOIN NAME=Bob");
                bob.readUntil("WELCOME");
                cara.send("g1 - JOIN NAME=Cara");
                cara.readUntil("WELCOME");
                alice.send("g1 p1 START");
                alice.readUntil("TURN PLAYER=p1 PHASE=BET1");
                bob.readUntil("TURN PLAYER=p1 PHASE=BET1");
                cara.readUntil("TURN PLAYER=p1 PHASE=BET1");
                alice.send("g1 p1 CHECK");
                bob.readUntil("TURN PLAYER=p2 PHASE=BET1");
                bob.send("g1 p2 CHECK");
                cara.readUntil("TURN PLAYER=p3 PHASE=BET1");
                cara.send("g1 p3 CHECK");
                bob.readUntil("TURN PLAYER=p1 PHASE=DRAW");
                cara.readUntil("TURN PLAYER=p1 PHASE=DRAW");
                alice.send("g1 p1 DRAW CARDS=-");
                bob.readUntil("TURN PLAYER=p2 PHASE=DRAW");
                cara.readUntil("TURN PLAYER=p2 PHASE=DRAW");

                bob.close();                                            // Bob is drawing now

                cara.expect("g1 - PLAYER_LEFT PLAYER=p2", "g1 - TURN PLAYER=p3 PHASE=DRAW TO_CALL=0");
            }
        }
    }

    // ------------------------------------------------------------- Framing

    @Test
    void aLineSplitIntoPiecesAndTwoLinesInOneWriteAreBothUnderstood() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient client = new TestClient(server)) {
                client.sendRaw("- - HEL".getBytes(StandardCharsets.UTF_8));
                Thread.sleep(40);
                client.sendRaw("LO VERS".getBytes(StandardCharsets.UTF_8));
                Thread.sleep(40);
                client.sendRaw("ION=1\n- - CREATE NAME=Ala\n".getBytes(StandardCharsets.UTF_8));   // two lines at once

                client.expect("- - OK ACTION=HELLO",
                        "g1 p1 WELCOME GAME=g1 PLAYER=p1",
                        "g1 - PLAYER_JOINED PLAYER=p1 NAME=Ala");
            }
        }
    }

    @Test
    void aMultiByteCharacterSplitBetweenTwoPacketsIsKeptWhole() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient client = TestClient.greeted(server)) {
                byte[] line = "- - CREATE NAME=Zażółć\n".getBytes(StandardCharsets.UTF_8);
                int cut = 0;
                for (int i = 0; i < line.length; i++) {
                    if ((line[i] & 0xFF) == 0xC5) {                     // first byte of the two-byte letter "ż"
                        cut = i + 1;
                        break;
                    }
                }
                byte[] first = java.util.Arrays.copyOfRange(line, 0, cut);
                byte[] second = java.util.Arrays.copyOfRange(line, cut, line.length);

                client.sendRaw(first);
                Thread.sleep(40);
                client.sendRaw(second);

                client.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Zażółć");
            }
        }
    }

    @Test
    void aTooLongLineIsAnsweredAndTheConnectionIsClosed() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient client = TestClient.greeted(server)) {
                client.sendRaw(("x".repeat(500)).getBytes(StandardCharsets.UTF_8));   // no line ending at all

                client.expect("- - ERR CODE=LINE_TOO_LONG");
                client.expectClosed();
            }
        }
    }

    @Test
    void invalidUtf8IsAnsweredAndTheConnectionIsClosed() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient client = TestClient.greeted(server)) {
                client.sendRaw(new byte[] {'-', ' ', '-', ' ', (byte) 0xC3, (byte) 0x28, '\n'});

                client.expect("- - ERR CODE=BAD_SYNTAX");
                client.expectClosed();
            }
        }
    }

    @Test
    void aClientThatSendsCrLfIsUnderstood() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient client = new TestClient(server)) {
                client.sendRaw("- - HELLO VERSION=1\r\n".getBytes(StandardCharsets.UTF_8));

                client.expect("- - OK ACTION=HELLO");
            }
        }
    }
}
