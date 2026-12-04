package server;

import cards.Deck;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P-T8: a full game for 3 players and then one for 4 players in the same server process, both played through
 * the betting, the draw and the showdown. The decks are fixed (test only), so the winners are known.
 */
class ServerShowdownTest {

    private static final String[] THREE = {"AS AH 7D 4C 2S", "KS KH 9D 5C 3S", "QS JH 8D 6C 3H"};
    private static final String[] FOUR = {"AS AH 7D 4C 2S", "KS KH 9D 5C 3S", "AC AD 7H 4D 2H", "QS JH 8D 6C 3H"};

    /** The first game gets the deck for 3 players, the second the deck for 4. */
    private static Supplier<Deck> threeThenFour() {
        Supplier<Deck> three = Decks.fixed("2C 3C 4D 5D 6D", THREE);
        Supplier<Deck> four = Decks.fixed("2C 3C 5D 6D 9C", FOUR);
        AtomicInteger calls = new AtomicInteger();
        return () -> calls.getAndIncrement() == 0 ? three.get() : four.get();
    }

    /**
     * Plays one game in which everybody checks, nobody exchanges cards and the showdown decides. Returns the lines
     * that client 0 saw from the showdown on; every client's own hand and the common end are checked on the way.
     */
    private static List<String> playToShowdown(List<TestClient> clients, String[] hands, String game)
            throws IOException {
        int n = clients.size();
        TestClient first = clients.get(0);
        first.send("- - CREATE NAME=P1 PLAYERS=" + n);
        assertEquals(game, first.read().split(" ")[0]);
        first.readUntil("PLAYER_JOINED PLAYER=p1");
        for (int k = 1; k < n; k++) {
            clients.get(k).send(game + " - JOIN NAME=P" + (k + 1));
            clients.get(k).readUntil("WELCOME");
        }
        first.send(game + " p1 START");
        for (int k = 0; k < n; k++) {
            List<String> lines = clients.get(k).readUntil(game + " - TURN PLAYER=p1 PHASE=BET1 TO_CALL=0");
            String expectedHand = game + " p" + (k + 1) + " HAND CARDS=" + hands[k].replace(' ', ',');
            assertTrue(lines.contains(expectedHand), expectedHand + " missing in " + lines);
        }

        // BET1: everybody checks in turn
        for (int k = 1; k <= n; k++) {
            clients.get(k - 1).send(game + " p" + k + " CHECK");
            String next = k < n ? "TURN PLAYER=p" + (k + 1) + " PHASE=BET1" : "TURN PLAYER=p1 PHASE=DRAW";
            for (TestClient client : clients) {
                client.readUntil(game + " - " + next);
            }
        }
        // DRAW: everybody keeps the hand
        for (int k = 1; k <= n; k++) {
            clients.get(k - 1).send(game + " p" + k + " DRAW CARDS=-");
            String next = k < n ? "TURN PLAYER=p" + (k + 1) + " PHASE=DRAW" : "TURN PLAYER=p1 PHASE=BET2";
            for (TestClient client : clients) {
                client.readUntil(game + " - " + next);
            }
        }
        // BET2: everybody checks; the last check ends the hand
        for (int k = 1; k <= n; k++) {
            clients.get(k - 1).send(game + " p" + k + " CHECK");
            if (k < n) {
                for (TestClient client : clients) {
                    client.readUntil(game + " - TURN PLAYER=p" + (k + 1) + " PHASE=BET2");
                }
            }
        }
        List<String> result = null;
        for (TestClient client : clients) {
            List<String> lines = client.readUntil(game + " - END REASON=NORMAL");
            for (int k = 0; k < n; k++) {
                String shown = game + " - SHOWDOWN PLAYER=p" + (k + 1) + " CARDS=" + hands[k].replace(' ', ',');
                assertTrue(lines.stream().anyMatch(line -> line.startsWith(shown)), shown + " missing in " + lines);
            }
            if (result == null) {
                result = lines;
            } else {
                assertEquals(result.stream().filter(l -> l.contains(" PAYOUT ")).toList(),
                        lines.stream().filter(l -> l.contains(" PAYOUT ")).toList());
            }
        }
        return result;
    }

    private static String payout(List<String> lines) {
        return lines.stream().filter(line -> line.contains(" PAYOUT ")).findFirst().orElseThrow();
    }

    private static void awaitGames(Server server, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (server.gameCount() != expected && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(expected, server.gameCount());
    }

    @Test
    void aFullGameForThreeAndThenForFourEndsInTheShowdownWithoutLeftovers() throws Exception {
        try (Server server = new Server(0, 2, threeThenFour())) {
            server.start();
            try (TestClient a = TestClient.greeted(server); TestClient b = TestClient.greeted(server);
                 TestClient c = TestClient.greeted(server); TestClient d = TestClient.greeted(server)) {

                // 3 players: a pair of aces beats a pair of kings and a high card; the pot is the 3 antes
                List<String> three = playToShowdown(List.of(a, b, c), THREE, "g1");
                assertEquals("g1 - PAYOUT WINNERS=p1:3 STACKS=p1:102,p2:99,p3:99", payout(three));
                awaitGames(server, 0);

                // 4 players, same connections, same server: chips are new (100 each), the deck is another one,
                // and two equal hands (pair of aces with the same kickers) share the pot of 4 antes
                List<String> four = playToShowdown(List.of(a, b, c, d), FOUR, "g2");
                assertEquals("g2 - PAYOUT WINNERS=p1:2,p3:2 STACKS=p1:101,p2:99,p3:101,p4:99", payout(four));
                awaitGames(server, 0);
            }
        }
    }
}