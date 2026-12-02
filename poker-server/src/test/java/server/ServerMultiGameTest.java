package server;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P-T8 and P7: games one after another and side by side in one server process. */
class ServerMultiGameTest {

    /**
     * Plays one hand that ends by folds, with the clients as players p1..pN: p1 creates the game and bets, all
     * others fold in turn. Returns the id of the game.
     */
    static String foldGame(List<TestClient> clients) throws IOException {
        int n = clients.size();
        TestClient first = clients.get(0);
        first.send("- - CREATE NAME=P1 PLAYERS=" + n);
        String game = first.read().split(" ")[0];
        assertEquals(game + " - PLAYER_JOINED PLAYER=p1 NAME=P1", first.read());
        for (int k = 1; k < n; k++) {
            clients.get(k).send(game + " - JOIN NAME=P" + (k + 1));
            assertEquals(game + " p" + (k + 1) + " WELCOME GAME=" + game + " PLAYER=p" + (k + 1),
                    clients.get(k).read());
        }
        first.send(game + " p1 START");
        for (TestClient client : clients) {
            client.readUntil(game + " - TURN PLAYER=p1 PHASE=BET1 TO_CALL=0");
        }
        first.send(game + " p1 BET");
        for (TestClient client : clients) {
            client.readUntil(game + " - TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
        }
        for (int k = 2; k <= n; k++) {
            clients.get(k - 1).send(game + " p" + k + " FOLD");
            if (k < n) {
                for (TestClient client : clients) {
                    client.readUntil(game + " - TURN PLAYER=p" + (k + 1) + " PHASE=BET1 TO_CALL=5");
                }
            }
        }
        StringBuilder stacks = new StringBuilder("p1:" + (99 + n));
        for (int k = 2; k <= n; k++) {
            stacks.append(",p").append(k).append(":99");
        }
        String payout = game + " - PAYOUT WINNERS=p1:" + (n + 5) + " STACKS=" + stacks;
        for (TestClient client : clients) {
            List<String> lines = client.readUntil("END REASON=FOLDS");
            assertTrue(lines.contains(payout), payout + " missing in " + lines);
        }
        return game;
    }

    @Test
    void aGameForThreeAndThenOneForFourWithoutRestartingTheServer() throws Exception {
        try (Server server = new Server(0, 2)) {              // the default is 2; the games ask for 3 and 4
            server.start();
            try (TestClient a = TestClient.greeted(server); TestClient b = TestClient.greeted(server);
                 TestClient c = TestClient.greeted(server); TestClient d = TestClient.greeted(server)) {
                assertEquals("g1", foldGame(List.of(a, b, c)));
                // the same connections play again: after END they are free
                assertEquals("g2", foldGame(List.of(a, b, c, d)));
            }
        }
    }

    /** Waits (with a limit) until the server holds the given number of games. */
    private static void awaitGames(Server server, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (server.gameCount() != expected && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(expected, server.gameCount());
    }

    @Test
    void aFinishedGameIsRemovedFromTheServer() throws Exception {
        try (Server server = new Server(0, 2)) {
            server.start();
            try (TestClient a = TestClient.greeted(server); TestClient b = TestClient.greeted(server)) {
                foldGame(List.of(a, b));
                awaitGames(server, 0);

                foldGame(List.of(a, b));
                awaitGames(server, 0);

                a.send("- - CREATE NAME=Alice PLAYERS=2");        // a game in the lobby exists
                a.readUntil("PLAYER_JOINED");
                awaitGames(server, 1);
                a.send("g3 p1 LEAVE");                              // the last player leaves: it is removed too
                a.expect("g3 p1 OK ACTION=LEAVE");
                awaitGames(server, 0);
            }
        }
    }

    @Test
    void nothingLeaksFromOneGameIntoTheNext() throws Exception {
        try (Server server = new Server(0, 2, Decks.aliceWins())) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient bob = TestClient.greeted(server)) {
                foldGame(List.of(alice, bob));
                foldGame(List.of(alice, bob));
                alice.send("g2 p1 STATUS");                        // g2 is over: no seat any more
                alice.expect("- - ERR CODE=NOT_JOINED");
                alice.send("- - CREATE NAME=Alice PLAYERS=2");
                alice.expect("g3 p1 WELCOME GAME=g3 PLAYER=p1", "g3 - PLAYER_JOINED PLAYER=p1 NAME=Alice");
                alice.send("g3 p1 STATUS");
                alice.expect("g3 p1 STATUS PHASE=LOBBY POT=0 TURN=- STACKS=p1:100 FOLDED=-");   // fresh chips
            }
        }
    }

    @Test
    void twoGamesMakeProgressSideBySideAndOneFailingDoesNotHarmTheOther() throws Exception {
        try (Server server = new Server(0, 2)) {
            server.start();
            try (TestClient alice = TestClient.greeted(server); TestClient cara = TestClient.greeted(server);
                 TestClient dan = TestClient.greeted(server)) {
                TestClient bob = TestClient.greeted(server);
                alice.send("- - CREATE NAME=Alice");
                alice.readUntil("PLAYER_JOINED PLAYER=p1");
                bob.send("g1 - JOIN NAME=Bob");
                bob.readUntil("WELCOME");
                alice.readUntil("PLAYER_JOINED PLAYER=p2");
                cara.send("- - CREATE NAME=Cara");
                cara.readUntil("PLAYER_JOINED PLAYER=p1");
                dan.send("g2 - JOIN NAME=Dan");
                dan.readUntil("WELCOME");
                cara.readUntil("PLAYER_JOINED PLAYER=p2");

                alice.send("g1 p1 START");
                alice.readUntil("g1 - TURN PLAYER=p1 PHASE=BET1");
                bob.readUntil("g1 - TURN PLAYER=p1 PHASE=BET1");
                cara.send("g2 p1 START");
                cara.readUntil("g2 - TURN PLAYER=p1 PHASE=BET1");
                dan.readUntil("g2 - TURN PLAYER=p1 PHASE=BET1");

                // g1 is stopped after the first bet, g2 moves on
                alice.send("g1 p1 BET");
                alice.readUntil("g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");
                bob.readUntil("g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=5");

                cara.send("g2 p1 CHECK");
                dan.readUntil("g2 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=0");
                cara.readUntil("g2 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=0");
                dan.send("g2 p2 CHECK");
                dan.readUntil("g2 - TURN PLAYER=p1 PHASE=DRAW");
                cara.readUntil("g2 - TURN PLAYER=p1 PHASE=DRAW");

                // back in g1, the game is where it was left
                bob.send("g1 p2 CALL");
                alice.readUntil("g1 - MOVED PLAYER=p2 MOVE=CALL POT=12");
                alice.readUntil("g1 - TURN PLAYER=p1 PHASE=DRAW");

                // Bob disconnects: only g1 is affected
                bob.close();
                List<String> g1End = alice.readUntil("END REASON=DISCONNECT");
                assertTrue(g1End.contains("g1 - PAYOUT WINNERS=p1:12 STACKS=p1:106,p2:94"), g1End.toString());

                // g2 carries on to a normal end
                cara.send("g2 p1 DRAW CARDS=-");
                cara.readUntil("g2 - TURN PLAYER=p2 PHASE=DRAW");
                dan.readUntil("g2 - TURN PLAYER=p2 PHASE=DRAW");
                dan.send("g2 p2 DRAW CARDS=-");
                cara.readUntil("g2 - TURN PLAYER=p1 PHASE=BET2");
                dan.readUntil("g2 - TURN PLAYER=p1 PHASE=BET2");
                cara.send("g2 p1 CHECK");
                dan.readUntil("g2 - TURN PLAYER=p2 PHASE=BET2");
                cara.readUntil("g2 - TURN PLAYER=p2 PHASE=BET2");
                dan.send("g2 p2 CHECK");
                List<String> g2End = cara.readUntil("END REASON=NORMAL");
                String payout = g2End.stream().filter(line -> line.contains(" PAYOUT ")).findFirst().orElseThrow();
                int paid = 0;
                for (String winner : payout.split("WINNERS=")[1].split(" ")[0].split(",")) {
                    paid += Integer.parseInt(winner.split(":")[1]);
                }
                assertEquals(2, paid);                                // the two antes
            }
        }
    }

    @Test
    void manyGamesAtTheSameTimeEachKeepTheirOwnState() throws Exception {
        int games = 8;
        try (Server server = new Server(0, 2)) {
            server.start();
            ExecutorService pool = Executors.newFixedThreadPool(games);
            try {
                List<Future<String>> results = new ArrayList<>();
                for (int i = 0; i < games; i++) {
                    Callable<String> task = () -> {
                        try (TestClient a = TestClient.greeted(server); TestClient b = TestClient.greeted(server);
                             TestClient c = TestClient.greeted(server)) {
                            return foldGame(List.of(a, b, c));
                        }
                    };
                    results.add(pool.submit(task));
                }
                java.util.Set<String> ids = new java.util.HashSet<>();
                for (Future<String> result : results) {
                    ids.add(result.get(30, TimeUnit.SECONDS));       // an exception in a task fails the test here
                }
                assertEquals(games, ids.size());
            } finally {
                pool.shutdownNow();
                pool.awaitTermination(5, TimeUnit.SECONDS);
            }
        }
    }
}
