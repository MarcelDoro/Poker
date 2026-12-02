package server;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P-T3 / P-T7: one real server, real sockets, a whole hand with a fixed deck. */
class ServerGameTest {

    private static void both(TestClient a, TestClient b, String... lines) throws IOException {
        a.expect(lines);
        b.expect(lines);
    }

    /** Alice creates a game, Bob joins; every line of the lobby is consumed. */
    private static void seat(TestClient alice, TestClient bob) throws IOException {
        alice.send("- - CREATE NAME=Alice");
        alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
        bob.send("g1 - JOIN NAME=Bob");
        bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
        alice.expect("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
    }

    /** Alice starts the hand; the lines of the start are consumed. */
    private static void startHand(TestClient alice, TestClient bob) throws IOException {
        alice.send("g1 p1 START");
        alice.expect("g1 p1 OK ACTION=START");
        both(alice, bob, "g1 - STARTED PLAYERS=p1:Alice,p2:Bob ANTE=1");
        alice.expect("g1 p1 HAND CARDS=AS,AH,7D,4C,2S");
        bob.expect("g1 p2 HAND CARDS=KS,KH,9D,5C,3S");
        both(alice, bob, "g1 - PHASE NAME=BET1", "g1 - TURN PLAYER=p1 PHASE=BET1 TO_CALL=0");
    }

    @Test
    void aWholeHandFromHelloToPayout() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                seat(alice, bob);
                startHand(alice, bob);

                alice.send("g1 p1 BET");
                alice.expect("g1 p1 OK ACTION=BET");
                both(alice, bob, "g1 - MOVED PLAYER=p1 MOVE=BET POT=7",
                        "g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");

                bob.send("g1 p2 CALL");
                bob.expect("g1 p2 OK ACTION=CALL");
                both(alice, bob, "g1 - MOVED PLAYER=p2 MOVE=CALL POT=12", "g1 - PHASE NAME=DRAW",
                        "g1 - TURN PLAYER=p1 PHASE=DRAW TO_CALL=0");

                alice.send("g1 p1 DRAW CARDS=2,3,4");
                alice.expect("g1 p1 OK ACTION=DRAW", "g1 p1 HAND CARDS=AS,AH,AC,QD,JC");
                both(alice, bob, "g1 - DREW PLAYER=p1 COUNT=3", "g1 - TURN PLAYER=p2 PHASE=DRAW TO_CALL=0");

                bob.send("g1 p2 DRAW CARDS=3,4");
                bob.expect("g1 p2 OK ACTION=DRAW", "g1 p2 HAND CARDS=KS,KH,9D,KD,2H");
                both(alice, bob, "g1 - DREW PLAYER=p2 COUNT=2", "g1 - PHASE NAME=BET2",
                        "g1 - TURN PLAYER=p1 PHASE=BET2 TO_CALL=0");

                alice.send("g1 p1 CHECK");
                alice.expect("g1 p1 OK ACTION=CHECK");
                both(alice, bob, "g1 - MOVED PLAYER=p1 MOVE=CHECK POT=12",
                        "g1 - TURN PLAYER=p2 PHASE=BET2 TO_CALL=0");

                bob.send("g1 p2 BET");
                bob.expect("g1 p2 OK ACTION=BET");
                both(alice, bob, "g1 - MOVED PLAYER=p2 MOVE=BET POT=17",
                        "g1 - TURN PLAYER=p1 PHASE=BET2 TO_CALL=5");

                alice.send("g1 p1 CALL");
                alice.expect("g1 p1 OK ACTION=CALL");
                both(alice, bob,
                        "g1 - MOVED PLAYER=p1 MOVE=CALL POT=22",
                        "g1 - PHASE NAME=SHOWDOWN",
                        "g1 - SHOWDOWN PLAYER=p1 CARDS=AS,AH,AC,QD,JC CATEGORY=THREE_OF_A_KIND",
                        "g1 - SHOWDOWN PLAYER=p2 CARDS=KS,KH,9D,KD,2H CATEGORY=THREE_OF_A_KIND",
                        "g1 - PAYOUT WINNERS=p1:22 STACKS=p1:111,p2:89",
                        "g1 - END REASON=NORMAL");
                alice.expectSilence();
                bob.expectSilence();
            }
        }
    }

    @Test
    void aHandThatEndsWithAFoldHasNoDrawAndNoShowdown() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                seat(alice, bob);
                startHand(alice, bob);

                alice.send("g1 p1 BET");
                alice.expect("g1 p1 OK ACTION=BET");
                both(alice, bob, "g1 - MOVED PLAYER=p1 MOVE=BET POT=7",
                        "g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
                bob.send("g1 p2 FOLD");
                bob.expect("g1 p2 OK ACTION=FOLD");

                both(alice, bob, "g1 - MOVED PLAYER=p2 MOVE=FOLD POT=7",
                        "g1 - PAYOUT WINNERS=p1:7 STACKS=p1:101,p2:99",
                        "g1 - END REASON=FOLDS");
                alice.expectSilence();
            }
        }
    }

    @Test
    void aWinnerByFoldsNeverShowsCards() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                seat(alice, bob);
                startHand(alice, bob);
                alice.send("g1 p1 BET");
                bob.readUntil("TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
                bob.send("g1 p2 FOLD");

                List<String> lines = bob.readUntil("END REASON=FOLDS");

                for (String line : lines) {
                    assertFalse(line.contains("SHOWDOWN"), line);
                    assertFalse(line.contains("AS,AH"), line);
                }
            }
        }
    }

    // ----------------------------------------------------------- Privacy

    /** Splits a line into words so that a card such as AH is found only as a whole word. */
    private static List<String> words(String line) {
        return List.of(line.split("[ =,:]"));
    }

    @Test
    void nobodyReceivesTheCardsOfAnotherPlayerBeforeTheShowdown() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                seat(alice, bob);
                alice.send("g1 p1 START");
                alice.readUntil("TURN PLAYER=p1 PHASE=BET1");
                bob.readUntil("TURN PLAYER=p1 PHASE=BET1");

                List<String> aliceLines = new ArrayList<>();
                List<String> bobLines = new ArrayList<>();
                step(alice, bob, "g1 p1 BET", "TURN PLAYER=p2 PHASE=BET1 TO_CALL=5", aliceLines, bobLines, alice);
                step(alice, bob, "g1 p2 CALL", "TURN PLAYER=p1 PHASE=DRAW", aliceLines, bobLines, bob);
                step(alice, bob, "g1 p1 DRAW CARDS=2,3,4", "TURN PLAYER=p2 PHASE=DRAW", aliceLines, bobLines, alice);
                step(alice, bob, "g1 p2 DRAW CARDS=3,4", "TURN PLAYER=p1 PHASE=BET2", aliceLines, bobLines, bob);
                step(alice, bob, "g1 p1 CHECK", "TURN PLAYER=p2 PHASE=BET2", aliceLines, bobLines, alice);
                step(alice, bob, "g1 p2 BET", "TURN PLAYER=p1 PHASE=BET2 TO_CALL=5", aliceLines, bobLines, bob);

                // Everything before the final call: no card of the other player, no private line of the other.
                for (String line : bobLines) {
                    assertFalse(line.contains(" p1 HAND"), line);
                    for (String card : List.of("AS", "AH", "7D", "4C", "2S", "AC", "QD", "JC")) {
                        assertFalse(words(line).contains(card), card + " leaked to Bob in: " + line);
                    }
                }
                for (String line : aliceLines) {
                    assertFalse(line.contains(" p2 HAND"), line);
                    for (String card : List.of("KS", "KH", "9D", "5C", "3S", "KD", "2H")) {
                        assertFalse(words(line).contains(card), card + " leaked to Alice in: " + line);
                    }
                }

                alice.send("g1 p1 CALL");
                List<String> end = bob.readUntil("END REASON=NORMAL");
                assertTrue(end.contains("g1 - SHOWDOWN PLAYER=p1 CARDS=AS,AH,AC,QD,JC CATEGORY=THREE_OF_A_KIND"));
            }
        }
    }

    /** Sends a command for one client and reads both clients up to the marker, storing what each received. */
    private static void step(TestClient alice, TestClient bob, String command, String marker,
                             List<String> aliceLines, List<String> bobLines, TestClient sender) throws IOException {
        sender.send(command);
        aliceLines.addAll(alice.readUntil(marker));
        bobLines.addAll(bob.readUntil(marker));
    }

    @Test
    void statusShowsOnlyTheCardsOfTheAsker() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                alice.send("- - CREATE NAME=Alice");
                alice.expect("g1 p1 WELCOME GAME=g1 PLAYER=p1", "g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                alice.send("g1 p1 STATUS");
                alice.expect("g1 p1 STATUS PHASE=LOBBY POT=0 TURN=- STACKS=p1:100 FOLDED=-");

                bob.send("g1 - JOIN NAME=Bob");
                bob.expect("g1 p2 WELCOME GAME=g1 PLAYER=p2", "g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                alice.expect("g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob");
                startHand(alice, bob);

                bob.send("g1 p2 STATUS");
                bob.expect("g1 p2 STATUS PHASE=BET1 POT=2 TURN=p1 STACKS=p1:99,p2:99 FOLDED=- "
                        + "CARDS=KS,KH,9D,5C,3S");
                alice.send("g1 p1 STATUS");
                alice.expect("g1 p1 STATUS PHASE=BET1 POT=2 TURN=p1 STACKS=p1:99,p2:99 FOLDED=- "
                        + "CARDS=AS,AH,7D,4C,2S");
                alice.expectSilence();
                bob.expectSilence();
            }
        }
    }

    // ---------------------------------------------------- Wrong requests

    @Test
    void aMoveOutOfTurnOrForSomeoneElseIsRejectedAndNobodyIsTold() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                seat(alice, bob);
                startHand(alice, bob);

                bob.send("g1 p2 CHECK");                      // Alice's turn
                bob.expect("g1 p2 ERR CODE=OUT_OF_TURN");
                bob.send("g1 p1 FOLD");                       // Bob tries to act as Alice
                bob.expect("g1 p2 ERR CODE=WRONG_IDENTITY");
                bob.send("g2 p2 CHECK");                      // another game's id
                bob.expect("g1 p2 ERR CODE=WRONG_IDENTITY");
                alice.expectSilence();

                // The game is unchanged: Alice can still make the first bet, the pot is as before.
                alice.send("g1 p1 BET");
                alice.expect("g1 p1 OK ACTION=BET");
                both(alice, bob, "g1 - MOVED PLAYER=p1 MOVE=BET POT=7",
                        "g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
            }
        }
    }

    @Test
    void illegalMovesAreRejectedAndTheHandCarriesOn() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                seat(alice, bob);
                startHand(alice, bob);

                alice.send("g1 p1 CALL");                     // nothing to call
                alice.expect("g1 p1 ERR CODE=INVALID_BET");
                alice.send("g1 p1 RAISE");                    // nothing to raise
                alice.expect("g1 p1 ERR CODE=INVALID_BET");
                alice.send("g1 p1 DRAW CARDS=0");             // not the draw phase
                alice.expect("g1 p1 ERR CODE=WRONG_PHASE");
                alice.send("g1 p1 START");                    // already started
                alice.expect("g1 p1 ERR CODE=WRONG_PHASE");
                bob.expectSilence();

                alice.send("g1 p1 BET");
                alice.expect("g1 p1 OK ACTION=BET");
                bob.readUntil("TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
                alice.readUntil("TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
                bob.send("g1 p2 CHECK");                      // a bet is pending
                bob.expect("g1 p2 ERR CODE=INVALID_BET");
                bob.send("g1 p2 CALL");
                alice.readUntil("TURN PLAYER=p1 PHASE=DRAW");
                bob.readUntil("TURN PLAYER=p1 PHASE=DRAW");

                alice.send("g1 p1 BET");                      // betting in the draw phase
                alice.expect("g1 p1 ERR CODE=WRONG_PHASE");
                alice.send("g1 p1 DRAW CARDS=0,1,2,3");       // more than 3 cards
                alice.expect("g1 p1 ERR CODE=ILLEGAL_DRAW");
                alice.send("g1 p1 DRAW CARDS=1,1");           // duplicate
                alice.expect("g1 p1 ERR CODE=ILLEGAL_DRAW");
                alice.send("g1 p1 DRAW CARDS=9");             // out of range
                alice.expect("g1 p1 ERR CODE=ILLEGAL_DRAW");

                alice.send("g1 p1 DRAW CARDS=-");             // keeping the hand is legal
                alice.expect("g1 p1 OK ACTION=DRAW", "g1 p1 HAND CARDS=AS,AH,7D,4C,2S");
                both(alice, bob, "g1 - DREW PLAYER=p1 COUNT=0", "g1 - TURN PLAYER=p2 PHASE=DRAW TO_CALL=0");
            }
        }
    }

    @Test
    void theRaiseLimitIsEnforcedOverTheNetwork() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                seat(alice, bob);
                startHand(alice, bob);

                alice.send("g1 p1 BET");
                alice.readUntil("TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
                bob.readUntil("TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
                bob.send("g1 p2 RAISE");
                bob.expect("g1 p2 OK ACTION=RAISE");
                both(alice, bob, "g1 - MOVED PLAYER=p2 MOVE=RAISE POT=17",
                        "g1 - TURN PLAYER=p1 PHASE=BET1 TO_CALL=5");
                alice.send("g1 p1 RAISE");
                alice.expect("g1 p1 OK ACTION=RAISE");
                both(alice, bob, "g1 - MOVED PLAYER=p1 MOVE=RAISE POT=27",
                        "g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
                bob.send("g1 p2 RAISE");                      // the third raise is over the limit of two
                bob.expect("g1 p2 ERR CODE=INVALID_BET");
                bob.send("g1 p2 CALL");
                bob.expect("g1 p2 OK ACTION=CALL");
            }
        }
    }
}
