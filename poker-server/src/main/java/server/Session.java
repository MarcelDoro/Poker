package server;

import protocol.ClientAction;
import protocol.ErrorCode;
import protocol.LineFramer;
import protocol.Message;
import protocol.ProtocolException;
import protocol.Request;
import protocol.ServerMessages;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;

/**
 * One client connection: reads lines, checks the session rules and passes game commands to the game table.
 *
 * <p><strong>Responsibility:</strong> The state of the connection itself: whether HELLO has been done, and which
 * game and player the connection belongs to. A connection belongs to at most one player in one game. The ids in a
 * message are only compared with this binding; they never choose who acts, so a client cannot move for someone
 * else.</p>
 *
 * <p><strong>Threads:</strong> {@link #run} reads on one thread of its own. Other threads only call {@link #send},
 * which never blocks, so the order of lines to this client is the order they were queued (see {@link Outbox}).</p>
 */
final class Session {

    private static final int SUPPORTED_VERSION = 1;

    private final Server server;
    private final Socket socket;
    private final Outbox outbox;
    private final LineFramer framer = new LineFramer();

    private boolean greeted;

    private volatile GameTable table;
    private volatile int playerId;
    private volatile String gameRef = "-";
    private volatile String playerRef = "-";

    Session(Server server, Socket socket, int outboxCapacity) throws IOException {
        this.server = server;
        this.socket = socket;
        this.outbox = new Outbox(socket.getOutputStream(), outboxCapacity, this::closeSocket);
    }

    // -------------------------------------------------------------- Lifetime

    /** Starts the writer on the given executor and reads until the client disconnects. */
    void run(java.util.concurrent.Executor writers) {
        writers.execute(outbox::run);
        try {
            // Not closed here: closing the input stream would close the socket before the queued lines are written.
            InputStream in = socket.getInputStream();
            byte[] buffer = new byte[1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                for (String line : framer.feed(buffer, 0, read)) {
                    handleLine(line);
                }
            }
        } catch (ProtocolException e) {
            // framing errors cannot be recovered: tell the client and close
            send(ServerMessages.error(gameRef, playerRef, e.code()));
        } catch (IOException e) {
            // the connection was closed or broke: treat as a disconnect
        } finally {
            GameTable current = table;
            if (current != null) {
                current.disconnect(this);
            }
            outbox.closeAfterFlush();
            server.forget(this);
        }
    }

    /** Stops the connection at once (server shutdown or a client that is too slow). */
    void abort() {
        outbox.abort();
    }

    private void closeSocket() {
        try {
            socket.close();
        } catch (IOException e) {
            // already closed
        }
    }

    // ---------------------------------------------------------- Sending

    /** Queues a message for this client. Never blocks. */
    void send(Message message) {
        outbox.send(message.encode());
    }

    /** Answers a rejected command, addressed to this connection's ids (or {@code - -} before it has them). */
    void error(ErrorCode code) {
        send(ServerMessages.error(gameRef, playerRef, code));
    }

    // ---------------------------------------------------------- Binding

    void bind(GameTable game, int engineId, String gameId, String playerRefValue) {
        this.playerId = engineId;
        this.gameRef = gameId;
        this.playerRef = playerRefValue;
        this.table = game;
    }

    void unbind() {
        this.table = null;
        this.gameRef = "-";
        this.playerRef = "-";
    }

    /** The player id inside the game engine; meaningful only while bound. */
    int engineId() {
        return playerId;
    }

    String gameRef() {
        return gameRef;
    }

    String playerRef() {
        return playerRef;
    }

    // ---------------------------------------------------------- Commands

    private void handleLine(String line) {
        Request request;
        try {
            request = Request.parse(line);
        } catch (ProtocolException e) {
            error(e.code());
            return;
        }
        dispatch(request);
    }

    private void dispatch(Request request) {
        ClientAction action = request.action();
        if (action == ClientAction.QUIT) {
            quit();
            return;
        }
        if (!greeted) {
            if (action == ClientAction.HELLO) {
                hello(request);
            } else {
                error(ErrorCode.HELLO_REQUIRED);
            }
            return;
        }
        if (action == ClientAction.HELLO) {
            error(ErrorCode.ALREADY_GREETED);
            return;
        }
        GameTable current = table;
        if (current == null) {
            switch (action) {
                case CREATE -> create(request);
                case JOIN -> join(request);
                default -> error(ErrorCode.NOT_JOINED);
            }
            return;
        }
        if (action == ClientAction.CREATE || action == ClientAction.JOIN) {
            error(ErrorCode.ALREADY_JOINED);
            return;
        }
        if (!request.game().equals(gameRef) || !request.player().equals(playerRef)) {
            error(ErrorCode.WRONG_IDENTITY);
            return;
        }
        current.handle(this, request);
    }

    private void hello(Request request) {
        if (request.version() != SUPPORTED_VERSION) {
            error(ErrorCode.UNSUPPORTED_VERSION);
            return;
        }
        greeted = true;
        send(ServerMessages.ok("-", "-", ClientAction.HELLO));
    }

    private void create(Request request) {
        GameTable created = server.newTable(request.players(server.defaultPlayers()));
        if (created == null) {
            error(ErrorCode.SERVER_FULL);
            return;
        }
        created.join(this, request.name());
    }

    private void join(Request request) {
        GameTable found = server.table(request.game());
        if (found == null) {
            error(ErrorCode.GAME_NOT_FOUND);
            return;
        }
        found.join(this, request.name());
    }

    private void quit() {
        GameTable current = table;
        if (current != null) {
            current.disconnect(this);
        }
        outbox.closeAfterFlush();
    }
}
