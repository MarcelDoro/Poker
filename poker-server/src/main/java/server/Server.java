package server;

import cards.Deck;
import game.GameConfig;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.security.SecureRandom;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * The poker server: accepts TCP connections and gives each one a {@link Session}.
 *
 * <p><strong>Model of concurrency:</strong> every connection is read by a task on a virtual thread
 * ({@code Executors.newVirtualThreadPerTaskExecutor()}), and written by a second task, the connection's
 * {@link Outbox}. All changes of one game are serialized by that game's lock in {@link GameTable}; different games
 * do not share state, so they run in parallel. Virtual threads only make blocking I/O cheap: the locks are what
 * keep the game state consistent.</p>
 *
 * <p><strong>Readiness:</strong> The listening socket is bound in the constructor, so {@link #port()} is known and
 * clients can connect (they wait in the backlog) as soon as the constructor returns; {@link #start()} begins
 * accepting.</p>
 *
 * <p><strong>Decks:</strong> Every new game takes a deck from the supplier. The default is a deck shuffled with
 * {@link SecureRandom}; a fixed deck is only for tests and is never chosen by a client.</p>
 */
public final class Server implements AutoCloseable {

    /** Port used when none is given. */
    public static final int DEFAULT_PORT = 5555;

    private static final System.Logger LOG = System.getLogger("poker.server");
    private static final int MAX_GAMES = 1000;
    private static final int OUTBOX_CAPACITY = 256;

    private final ServerSocketChannel serverChannel;
    private final int defaultPlayers;
    private final Supplier<Deck> decks;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<Integer, GameTable> tables = new ConcurrentHashMap<>();
    private final Set<Session> sessions = ConcurrentHashMap.newKeySet();
    private final AtomicInteger nextGame = new AtomicInteger(1);
    private final CountDownLatch closed = new CountDownLatch(1);
    private volatile boolean closing;

    /**
     * Binds the listening socket.
     *
     * @param port           port to listen on; 0 chooses a free one (see {@link #port()})
     * @param defaultPlayers players per game when CREATE does not say, 2-4
     * @param decks          where each new game gets its deck
     * @throws IOException              if the port cannot be bound
     * @throws IllegalArgumentException if {@code defaultPlayers} is not 2-4
     */
    public Server(int port, int defaultPlayers, Supplier<Deck> decks) throws IOException {
        if (defaultPlayers < GameConfig.MIN_PLAYERS || defaultPlayers > GameConfig.MAX_PLAYERS) {
            throw new IllegalArgumentException("Default players must be 2-4");
        }
        this.defaultPlayers = defaultPlayers;
        this.decks = decks;
        this.serverChannel = ServerSocketChannel.open();
        try {
            serverChannel.bind(new InetSocketAddress(port));
        } catch (IOException e) {
            serverChannel.close();
            throw e;
        }
    }

    /**
     * Creates a server with securely shuffled decks.
     *
     * @param port           port to listen on; 0 chooses a free one
     * @param defaultPlayers players per game when CREATE does not say, 2-4
     * @throws IOException if the port cannot be bound
     */
    public Server(int port, int defaultPlayers) throws IOException {
        this(port, defaultPlayers, () -> Deck.shuffled(new SecureRandom()));
    }

    /**
     * The port the server listens on.
     *
     * @return the local port
     */
    public int port() {
        try {
            return ((InetSocketAddress) serverChannel.getLocalAddress()).getPort();
        } catch (IOException e) {
            throw new IllegalStateException("the server channel has no address", e);
        }
    }

    /** Starts accepting connections; returns at once. */
    public void start() {
        executor.execute(this::acceptLoop);
    }

    /** Blocks until the server is closed. */
    public void awaitClose() throws InterruptedException {
        closed.await();
    }

    /** Stops accepting, drops every connection and waits (with a limit) for the tasks to end. */
    @Override
    public void close() {
        closing = true;
        try {
            serverChannel.close();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "closing the listening socket failed", e);
        }
        for (Session session : sessions) {
            session.abort();
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        closed.countDown();
    }

    // ----------------------------------------------------------- Accepting

    private void acceptLoop() {
        while (!closing) {
            try {
                SocketChannel channel = serverChannel.accept();
                channel.setOption(StandardSocketOptions.TCP_NODELAY, true);
                Session session = new Session(this, channel, OUTBOX_CAPACITY);
                sessions.add(session);
                executor.execute(() -> session.run(executor));
            } catch (IOException e) {
                if (closing) {
                    return;
                }
                LOG.log(System.Logger.Level.WARNING, "accept failed", e);
                if (!serverChannel.isOpen()) {
                    return;
                }
            }
        }
    }

    // ------------------------------------------------------------- Games

    /**
     * Creates a game in the lobby.
     *
     * @param players players in this game, 2-4
     * @return the new table, or null if the server holds too many games
     */
    GameTable newTable(int players) {
        if (tables.size() >= MAX_GAMES) {
            return null;
        }
        int number = nextGame.getAndIncrement();
        GameTable table = new GameTable(this, number, GameConfig.defaults(players), decks.get());
        tables.put(number, table);
        return table;
    }

    /** Finds a game by id text such as {@code g3}, or null. */
    GameTable table(String ref) {
        return tables.get(Integer.parseInt(ref.substring(1)));
    }

    void remove(GameTable table) {
        tables.remove(table.number(), table);
    }

    /** Number of games that exist (lobby or running); a finished game is removed. */
    int gameCount() {
        return tables.size();
    }

    void forget(Session session) {
        sessions.remove(session);
    }

    int defaultPlayers() {
        return defaultPlayers;
    }

    // -------------------------------------------------------------- Main

    /**
     * Starts the server.
     *
     * @param args default number of players (2-4) and optionally the port
     */
    public static void main(String[] args) throws InterruptedException {
        if (args.length < 1 || args.length > 2) {
            usage();
            return;
        }
        int players;
        int port = DEFAULT_PORT;
        try {
            players = Integer.parseInt(args[0]);
            if (args.length == 2) {
                port = Integer.parseInt(args[1]);
            }
        } catch (NumberFormatException e) {
            usage();
            return;
        }
        if (players < GameConfig.MIN_PLAYERS || players > GameConfig.MAX_PLAYERS || port < 0 || port > 65535) {
            usage();
            return;
        }
        try (Server server = new Server(port, players)) {
            server.start();
            System.out.println("Poker server listening on port " + server.port()
                    + ", default players per game: " + players);
            Runtime.getRuntime().addShutdownHook(new Thread(server::close));
            server.awaitClose();
        } catch (IOException e) {
            System.err.println("Cannot start the server on port " + port + ": " + e.getMessage());
            System.exit(1);
        }
    }

    private static void usage() {
        System.err.println("Usage: java -jar poker-server.jar <defaultPlayers 2-4> [port]");
        System.exit(1);
    }
}
