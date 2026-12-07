package client;

import protocol.ClientAction;
import protocol.LineFramer;
import protocol.Message;
import protocol.ProtocolException;
import protocol.Request;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The console client: one loop for the network, one for the keyboard.
 *
 * <p><strong>Responsibility:</strong> The calling thread reads the socket and prints every event as soon as it
 * arrives, so the move of an opponent, the result and a lost connection show up without the user pressing Enter.
 * A second thread reads the keyboard and sends commands. The two share only the socket (writes are
 * synchronized), {@link ClientState} (synchronized) and the output ({@code Terminal}, synchronized).</p>
 *
 * <p><strong>Transport:</strong> A {@code SocketChannel} in blocking mode. Reads go through a {@code ByteBuffer} to
 * the {@code LineFramer}, which keeps an unfinished line (or a split UTF-8 character) for the next read. Writes
 * are repeated until the whole line has been accepted.</p>
 *
 * <p><strong>Ending:</strong> The session ends when the receive loop ends: the server closed the connection, a
 * read failed, or the user typed {@code quit} and the server closed after it (or, if it does not, the socket is
 * closed by this client after a short wait). Closing the socket is what ends the receive loop. Reading
 * {@code System.in} cannot be interrupted, so the keyboard thread is a daemon: it never keeps the program alive,
 * and {@link #run} does not wait for it. The socket is closed in {@code finally}, not left to the end of the
 * JVM.</p>
 *
 * <p>Usage: {@code java -jar poker-client.jar [host [port]]}, default {@code localhost 5555}.</p>
 */
public final class ClientApp {

    /** Port used when none is given. */
    public static final int DEFAULT_PORT = 5555;

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int QUIT_GRACE_MS = 2000;

    private ClientApp() {
    }

    /**
     * Starts the client.
     *
     * @param args optional host and port
     */
    public static void main(String[] args) {
        if (args.length > 2) {
            System.err.println("Usage: java -jar poker-client.jar [host [port]]");
            System.exit(2);
        }
        String host = args.length >= 1 ? args[0] : "localhost";
        int port = DEFAULT_PORT;
        if (args.length == 2) {
            try {
                port = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                port = -1;
            }
            if (port < 1 || port > 65535) {
                System.err.println("The port must be a number from 1 to 65535: " + args[1]);
                System.exit(2);
            }
        }
        int code = run(host, port, System.in, System.out);
        if (code != 0) {
            System.exit(code);
        }
    }

    /**
     * Connects and runs one session. Returns when the connection has ended; it does not wait for the keyboard.
     *
     * @param host server host
     * @param port server port
     * @param keyboard where the user's commands come from
     * @param screen where everything is shown
     * @return 0 after a session, 1 if the server could not be reached
     */
    public static int run(String host, int port, InputStream keyboard, PrintStream screen) {
        Terminal terminal = new Terminal(screen);
        SocketChannel channel;
        try {
            channel = SocketChannel.open();
        } catch (IOException e) {
            terminal.show("Cannot open a connection (" + e.getMessage() + ")");
            return 1;
        }
        try {
            // the channel stays in blocking mode; the socket view of it offers a connect with a time limit
            channel.socket().connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            channel.setOption(StandardSocketOptions.TCP_NODELAY, true);
        } catch (IOException e) {
            closeQuietly(channel);
            terminal.show("Cannot connect to " + host + ":" + port + " (" + e.getMessage() + ")");
            return 1;
        }
        try {
            Link link = new Link(channel);
            ClientState state = new ClientState();
            Renderer renderer = new Renderer(state);
            Session session = new Session(channel, link, state, terminal);

            link.send(Request.hello(1).encode());
            terminal.show("Connected to " + host + ":" + port + ". Type help for the commands.");

            Thread keyboardLoop = new Thread(() -> session.readKeyboard(keyboard), "keyboard");
            keyboardLoop.setDaemon(true);
            keyboardLoop.start();

            session.receive(renderer);
            return 0;
        } catch (IOException e) {
            terminal.show("Connection error: " + e.getMessage());
            return 0;
        } finally {
            closeQuietly(channel);
        }
    }

    private static void closeQuietly(SocketChannel channel) {
        try {
            channel.close();
        } catch (IOException e) {
            // nothing more to do
        }
    }

    // ------------------------------------------------------------------ Parts

    /** The screen: lines of two threads must not be mixed. */
    private static final class Terminal {

        private final PrintStream out;

        Terminal(PrintStream out) {
            this.out = out;
        }

        synchronized void show(String text) {
            out.println(text);
            out.flush();
        }

        synchronized void show(List<String> lines) {
            for (String line : lines) {
                out.println(line);
            }
            out.flush();
        }
    }

    /**
     * The writing side of the channel; only whole lines, one at a time. A write may take only a part of the bytes
     * (a partial write), so it is repeated until the buffer is empty.
     */
    private static final class Link {

        private final SocketChannel channel;

        Link(SocketChannel channel) {
            this.channel = channel;
        }

        synchronized void send(String line) throws IOException {
            ByteBuffer bytes = ByteBuffer.wrap((line + "\n").getBytes(StandardCharsets.UTF_8));
            while (bytes.hasRemaining()) {
                channel.write(bytes);
            }
        }
    }

    /** One connection with its two loops. */
    private static final class Session {

        private final SocketChannel channel;
        private final Link link;
        private final ClientState state;
        private final Terminal terminal;
        private volatile boolean quitting;

        Session(SocketChannel channel, Link link, ClientState state, Terminal terminal) {
            this.channel = channel;
            this.link = link;
            this.state = state;
            this.terminal = terminal;
        }

        /** The network loop: runs until the connection ends. */
        void receive(Renderer renderer) {
            LineFramer framer = new LineFramer();
            ByteBuffer buffer = ByteBuffer.allocate(4096);
            try {
                // blocking mode: a read returns at least one byte, or -1 at the end of the stream
                while (channel.read(buffer) != -1) {
                    buffer.flip();
                    for (String line : framer.feed(buffer)) {
                        showEvent(renderer, line);
                    }
                    buffer.clear();
                }
            } catch (IOException | ProtocolException e) {
                if (!quitting) {
                    terminal.show("Connection lost: " + e.getMessage());
                }
            }
            terminal.show(quitting ? "Bye." : "Disconnected from the server.");
        }

        private void showEvent(Renderer renderer, String line) {
            try {
                terminal.show(renderer.render(Message.parse(line)));
            } catch (ProtocolException e) {
                terminal.show("Unreadable line from the server: " + line);
            }
        }

        /** The keyboard loop: runs on a daemon thread until quit, end of input or a failed send. */
        void readKeyboard(InputStream keyboard) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(keyboard, StandardCharsets.UTF_8));
            try {
                String input;
                while ((input = reader.readLine()) != null) {
                    Commands.Outcome outcome = Commands.translate(input, state);
                    switch (outcome.kind()) {
                        case SEND -> link.send(outcome.text());
                        case SHOW -> terminal.show(outcome.text());
                        case QUIT -> {
                            quit(outcome.text());
                            return;
                        }
                        case NOTHING -> {
                            // empty line
                        }
                    }
                }
                quit(Request.command(ClientAction.QUIT, "-", "-").encode());   // end of input counts as quit
            } catch (IOException e) {
                // the socket is closed: the receive loop reports it
            }
        }

        /** Says goodbye to the server and makes sure the socket is closed even if the server does not. */
        private void quit(String line) throws IOException {
            quitting = true;
            link.send(line);
            Thread closer = new Thread(() -> {
                try {
                    Thread.sleep(QUIT_GRACE_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                closeQuietly(channel);
            }, "closer");
            closer.setDaemon(true);
            closer.start();
        }
    }
}
