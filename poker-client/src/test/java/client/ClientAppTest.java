package client;

import org.junit.jupiter.api.Test;
import server.Server;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The real console client against the real server over TCP. A scripted "keyboard" types commands; the screen is
 * collected as text. Every wait has a time limit, and every client and the server are closed at the end.
 */
class ClientAppTest {

    private static final int WAIT_MS = 5000;

    /** A keyboard that the test types on; it blocks like System.in until a line is available. */
    private static final class Keyboard extends InputStream {

        private static final byte[] END = new byte[0];
        private final BlockingQueue<byte[]> lines = new LinkedBlockingQueue<>();
        private byte[] current = new byte[0];
        private int position;

        void type(String line) {
            lines.add((line + "\n").getBytes(StandardCharsets.UTF_8));
        }

        void endOfInput() {
            lines.add(END);
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            try {
                while (position >= current.length) {
                    current = lines.take();
                    position = 0;
                    if (current == END) {
                        lines.add(END);
                        return -1;
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
            int count = Math.min(length, current.length - position);
            System.arraycopy(current, position, target, offset, count);
            position += count;
            return count;
        }
    }

    /** One client program: its keyboard, its screen and the thread running it. */
    private static final class Console implements AutoCloseable {

        private final Keyboard keyboard = new Keyboard();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Future<Integer> exit;

        Console(String host, int port) {
            PrintStream screen = new PrintStream(bytes, true, StandardCharsets.UTF_8);
            exit = executor.submit(() -> ClientApp.run(host, port, keyboard, screen));
        }

        void type(String line) {
            keyboard.type(line);
        }

        String screen() {
            synchronized (bytes) {
                return bytes.toString(StandardCharsets.UTF_8);
            }
        }

        /** Waits until the text is on the screen. */
        void awaitText(String text) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS);
            while (!screen().contains(text)) {
                if (System.nanoTime() > deadline) {
                    fail("'" + text + "' did not appear in " + WAIT_MS + " ms. The screen shows:\n" + screen());
                }
                Thread.sleep(10);
            }
        }

        /** Waits for the program to end and returns its exit code; a hidden exception fails the test. */
        int awaitExit() throws Exception {
            try {
                return exit.get(WAIT_MS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                throw new AssertionError("the client did not end. The screen shows:\n" + screen());
            } catch (ExecutionException e) {
                throw new AssertionError("the client failed", e.getCause());
            }
        }

        @Override
        public void close() throws InterruptedException {
            keyboard.endOfInput();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(WAIT_MS, TimeUnit.MILLISECONDS), "client thread still running");
        }
    }

    private static Console connect(Server server) {
        return new Console("localhost", server.port());
    }

    @Test
    void opponentsMovesAndTheResultAppearWithoutTypingAnything() throws Exception {
        try (Server server = new Server(0, 2)) {
            server.start();
            try (Console alice = connect(server); Console bob = connect(server)) {
                alice.type("create Alice");
                alice.awaitText("You are in game g1 as p1");
                bob.type("join g1 Bob");
                bob.awaitText("You are in game g1 as p2");
                alice.awaitText("Bob joined as p2");

                alice.type("start");
                alice.awaitText("The game has started. Players: Alice, Bob");
                bob.awaitText("The game has started. Players: Alice, Bob");
                alice.awaitText("Your hand: [1]");
                bob.awaitText("Your hand: [1]");
                alice.awaitText(">>> Your turn (betting round 1): check, bet or fold.");

                alice.type("bet");
                // Bob types nothing, yet sees the move and is told that it is his turn
                bob.awaitText("Alice bet. Pot: 7");
                bob.awaitText(">>> Your turn (betting round 1). To stay in add 5 chips: call, raise or fold.");

                bob.type("fold");
                // Alice types nothing and still gets the result
                alice.awaitText("Winner: Alice +");
                alice.awaitText("Game over (everybody else folded).");
                bob.awaitText("Game over (everybody else folded).");

                // after the end both can start again on the same connection
                alice.type("create Alice 2");
                alice.awaitText("You are in game g2 as p1");
            }
        }
    }

    @Test
    void aWrongCommandIsRefusedByTheServerAndExplained() throws Exception {
        try (Server server = new Server(0, 2)) {
            server.start();
            try (Console alice = connect(server); Console bob = connect(server)) {
                alice.type("create Alice");
                alice.awaitText("You are in game g1 as p1");
                bob.type("join g1 Bob");
                bob.awaitText("You are in game g1 as p2");
                alice.type("start");
                bob.awaitText("Waiting for Alice (betting round 1)");
                alice.awaitText(">>> Your turn");
                bob.type("bet");                                    // it is Alice's turn
                bob.awaitText("Refused: it is not your turn");
                bob.type("start");
                bob.awaitText("Refused: only the player who created the game can do that");
                alice.type("bet");
                bob.awaitText("Alice bet");                         // the game was not changed by Bob's attempts
            }
        }
    }

    @Test
    void whenTheServerGoesAwayTheClientSaysSoAndEndsWithoutAnyInput() throws Exception {
        Server server = new Server(0, 2);
        server.start();
        try (Console alice = connect(server)) {
            alice.type("create Alice");
            alice.awaitText("You are in game g1 as p1");
            server.close();
            alice.awaitText("Disconnected from the server.");
            assertEquals(0, alice.awaitExit());                    // the keyboard is still waiting for a line
        } finally {
            server.close();
        }
    }

    @Test
    void theKeyboardThreadDoesNotKeepTheProgramAlive() throws Exception {
        try (Server server = new Server(0, 2)) {
            server.start();
            try (Console alice = connect(server)) {
                alice.type("create Alice");
                alice.awaitText("You are in game g1 as p1");
                Thread keyboardThread = Thread.getAllStackTraces().keySet().stream()
                        .filter(t -> t.getName().equals("keyboard") && t.isAlive()).findFirst().orElse(null);
                assertTrue(keyboardThread != null, "the keyboard loop has its own thread");
                assertTrue(keyboardThread.isDaemon(), "it must be a daemon thread");
            }
        }
    }

    @Test
    void quitLeavesAndEndsTheProgram() throws Exception {
        try (Server server = new Server(0, 2)) {
            server.start();
            try (Console alice = connect(server)) {
                alice.type("create Alice");
                alice.awaitText("You are in game g1 as p1");
                alice.type("quit");
                alice.awaitText("Bye.");
                assertEquals(0, alice.awaitExit());
                assertFalse(alice.screen().contains("Disconnected from the server."), alice.screen());
            }
        }
    }

    @Test
    void endOfInputIsTheSameAsQuit() throws Exception {
        try (Server server = new Server(0, 2)) {
            server.start();
            try (Console alice = connect(server)) {
                alice.type("create Alice");
                alice.awaitText("You are in game g1 as p1");
                alice.keyboard.endOfInput();
                alice.awaitText("Bye.");
                assertEquals(0, alice.awaitExit());
            }
        }
    }

    @Test
    void aServerThatIsNotThereIsReportedAndTheExitCodeSaysSo() throws Exception {
        int freePort;
        try (ServerSocket probe = new ServerSocket(0)) {
            freePort = probe.getLocalPort();
        }
        try (Console lonely = new Console("localhost", freePort)) {
            assertEquals(1, lonely.awaitExit());
            assertTrue(lonely.screen().contains("Cannot connect to localhost:" + freePort), lonely.screen());
        }
    }

    @Test
    void localMistakesNeverReachTheServer() throws Exception {
        try (Server server = new Server(0, 2)) {
            server.start();
            try (Console alice = connect(server)) {
                alice.type("bet");
                alice.awaitText("You are not in a game yet");
                alice.type("dance");
                alice.awaitText("Unknown command 'dance'");
                alice.type("create Alice");
                alice.awaitText("You are in game g1 as p1");
                alice.type("draw 9");
                alice.awaitText("Card numbers are 1 to 5");
                alice.type("join g1 Alice");                         // already seated: the server refuses it
                alice.awaitText("Refused: you are already in a game");
            }
        }
    }
}
