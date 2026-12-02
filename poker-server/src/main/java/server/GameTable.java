package server;

import cards.Card;
import cards.Deck;
import evaluation.HandEvaluator;
import exceptions.IllegalDrawException;
import exceptions.InsufficientChipsException;
import exceptions.InvalidBetException;
import exceptions.InvalidMoveException;
import exceptions.OutOfTurnException;
import exceptions.WrongPhaseException;
import game.*;
import protocol.ClientAction;
import protocol.ErrorCode;
import protocol.Message;
import protocol.Request;
import protocol.ServerMessages;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * One game on the server: the engine, the connections of its players and the lock that serializes it.
 *
 * <p><strong>Responsibility:</strong> Turns a checked client command into an engine call, and the result into
 * messages for the right players. It adds no rules of its own except who may start the game.</p>
 *
 * <p><strong>Consistency:</strong> Every public method takes the game's lock for its whole run, so two commands
 * can never both be validated against an old state. The messages for one command are created and queued inside
 * the lock; queuing never blocks (see {@link Outbox}), so a slow client cannot hold the lock, and the order of
 * events is the order of the commands.</p>
 *
 * <p><strong>Privacy:</strong> Messages are built from what each recipient may see. A hand is only ever put in a
 * message addressed to its owner; the cards of other players appear only in SHOWDOWN, for players who did not
 * fold.</p>
 *
 * <p><strong>End:</strong> When the hand ends, the table releases every connection (they can create or join
 * another game) and removes itself from the server.</p>
 */
final class GameTable {

    private final Server server;
    private final int number;
    private final String ref;
    private final GameConfig config;
    private final Game game;
    private final ReentrantLock lock = new ReentrantLock();

    /** Engine id to connection, in join order. */
    private final Map<Integer, Session> seats = new LinkedHashMap<>();
    private Session initiator;
    private int publishedPhases = 1;      // LOBBY is the first phase and needs no event
    private String lastTurn = "";
    private boolean someoneLeftDuringHand;
    private boolean finished;

    GameTable(Server server, int number, GameConfig config, Deck deck) {
        this.server = server;
        this.number = number;
        this.ref = "g" + number;
        this.config = config;
        this.game = new Game(config, deck);
    }

    int number() {
        return number;
    }

    // ------------------------------------------------------------- Lobby

    /** Seats a connection: WELCOME to it and PLAYER_JOINED to everybody. */
    void join(Session session, String name) {
        lock.lock();
        try {
            if (finished) {
                session.error(ErrorCode.GAME_NOT_FOUND);
                return;
            }
            if (game.phase() != Phase.LOBBY) {
                session.error(ErrorCode.WRONG_PHASE);
                return;
            }
            if (seats.size() >= config.players()) {
                session.error(ErrorCode.GAME_FULL);
                return;
            }
            int id;
            try {
                id = game.join(name);
            } catch (InvalidMoveException e) {
                session.error(codeFor(e));
                return;
            }
            seats.put(id, session);
            if (initiator == null) {
                initiator = session;
            }
            session.bind(this, id, ref, playerRef(id));
            session.send(ServerMessages.welcome(ref, playerRef(id)));
            broadcast(ServerMessages.publicEvent(ref, "PLAYER_JOINED", "PLAYER", playerRef(id), "NAME", name));
        } finally {
            lock.unlock();
        }
    }

    /** A connection ended (closed socket, QUIT): same as leaving. Does nothing if it has no seat here. */
    void disconnect(Session session) {
        lock.lock();
        try {
            removeSeat(session);
        } finally {
            lock.unlock();
        }
    }

    // ---------------------------------------------------------- Commands

    /** Runs a command of a seated player. The ids in the request were already compared with the binding. */
    void handle(Session session, Request request) {
        lock.lock();
        try {
            if (finished || !seats.containsValue(session)) {
                session.error(ErrorCode.NOT_JOINED);
                return;
            }
            switch (request.action()) {
                case START -> start(session);
                case STATUS -> status(session);
                case LEAVE -> {
                    session.send(ServerMessages.ok(ref, session.playerRef(), ClientAction.LEAVE));
                    removeSeat(session);
                }
                case CHECK, BET, CALL, RAISE, FOLD -> bettingMove(session, request.action());
                case DRAW -> draw(session, request.drawIndices());
                default -> session.error(ErrorCode.INVALID_MOVE);
            }
        } finally {
            lock.unlock();
        }
    }

    private void start(Session session) {
        if (session != initiator) {
            session.error(ErrorCode.NOT_AUTHORIZED);
            return;
        }
        if (game.phase() != Phase.LOBBY) {
            session.error(ErrorCode.WRONG_PHASE);
            return;
        }
        if (seats.size() < config.players()) {
            session.error(ErrorCode.NOT_ENOUGH_PLAYERS);
            return;
        }
        try {
            game.start();
        } catch (InvalidMoveException e) {
            session.error(codeFor(e));
            return;
        }
        session.send(ServerMessages.ok(ref, session.playerRef(), ClientAction.START));

        List<String> players = new ArrayList<>();
        for (PlayerView view : view(session).players()) {
            players.add(playerRef(view.id()) + ":" + view.name());
        }
        broadcast(ServerMessages.publicEvent(ref, "STARTED",
                "PLAYERS", String.join(",", players), "ANTE", Integer.toString(config.ante())));
        for (Session seat : seats.values()) {
            seat.send(handMessage(seat));
        }
        publishProgress();
    }

    private void bettingMove(Session session, ClientAction action) {
        int id = session.engineId();
        try {
            switch (action) {
                case CHECK -> game.check(id);
                case BET -> game.bet(id);
                case CALL -> game.call(id);
                case RAISE -> game.raise(id);
                default -> game.fold(id);
            }
        } catch (InvalidMoveException e) {
            session.error(codeFor(e));
            return;
        }
        session.send(ServerMessages.ok(ref, session.playerRef(), action));
        broadcast(ServerMessages.publicEvent(ref, "MOVED",
                "PLAYER", session.playerRef(), "MOVE", action.name(), "POT", Integer.toString(potAfterMove())));
        publishProgress();
    }

    private void draw(Session session, List<Integer> indices) {
        int id = session.engineId();
        try {
            game.draw(id, indices);
        } catch (InvalidMoveException e) {
            session.error(codeFor(e));
            return;
        }
        session.send(ServerMessages.ok(ref, session.playerRef(), ClientAction.DRAW));
        session.send(handMessage(session));
        broadcast(ServerMessages.publicEvent(ref, "DREW",
                "PLAYER", session.playerRef(), "COUNT", Integer.toString(indices.size())));
        publishProgress();
    }

    private void status(Session session) {
        GameView view = view(session);
        List<String> stacks = new ArrayList<>();
        List<String> folded = new ArrayList<>();
        List<Card> own = List.of();
        for (PlayerView player : view.players()) {
            stacks.add(playerRef(player.id()) + ":" + player.chips());
            if (player.folded()) {
                folded.add(playerRef(player.id()));
            }
            if (player.id() == session.engineId()) {
                own = player.cards();
            }
        }
        String turn = view.playerToAct() == -1 ? "-" : playerRef(view.playerToAct());
        List<String> keyValues = new ArrayList<>(List.of(
                "PHASE", view.phase().name(),
                "POT", Integer.toString(view.pot()),
                "TURN", turn,
                "STACKS", String.join(",", stacks),
                "FOLDED", folded.isEmpty() ? "-" : String.join(",", folded)));
        if (!own.isEmpty()) {
            keyValues.add("CARDS");
            keyValues.add(CardCodes.encode(own));
        }
        session.send(ServerMessages.privateMessage(ref, session.playerRef(), "STATUS",
                keyValues.toArray(new String[0])));
    }

    // ----------------------------------------------------------- Leaving

    /** Takes a connection out of the game: frees the seat in the lobby, folds the player during a hand. */
    private void removeSeat(Session session) {
        if (finished || !seats.containsValue(session)) {
            return;
        }
        int id = session.engineId();
        String leaving = session.playerRef();
        Phase phase = game.phase();
        seats.remove(id);
        session.unbind();
        game.leave(id);
        broadcast(ServerMessages.publicEvent(ref, "PLAYER_LEFT", "PLAYER", leaving));
        if (phase == Phase.LOBBY) {
            if (seats.isEmpty()) {
                finish();
            } else if (initiator == session) {
                initiator = seats.values().iterator().next();
            }
            return;
        }
        someoneLeftDuringHand = true;
        publishProgress();
    }

    // ------------------------------------------------------------ Events

    /**
     * Publishes what happened since the last call: new phases, the showdown and result, and whose turn it is.
     * TURN is sent whenever the phase, the player to act or the amount to call is different from the last TURN, so
     * a disconnect that does not change whose turn it is sends nothing.
     */
    private void publishProgress() {
        List<Phase> history = game.phaseHistory();
        int upTo = history.size();
        boolean ended = false;
        for (int i = publishedPhases; i < upTo; i++) {
            Phase phase = history.get(i);
            switch (phase) {
                case BET1, DRAW, BET2 -> broadcast(ServerMessages.publicEvent(ref, "PHASE", "NAME", phase.name()));
                case SHOWDOWN -> {
                    broadcast(ServerMessages.publicEvent(ref, "PHASE", "NAME", phase.name()));
                    publishShowdown();
                }
                case PAYOUT -> publishPayout();
                case END -> {
                    broadcast(ServerMessages.publicEvent(ref, "END", "REASON", endReason(history)));
                    ended = true;
                }
                default -> {
                    // ANTE and DEAL are announced by STARTED and HAND
                }
            }
        }
        publishedPhases = upTo;
        if (ended) {
            finish();
            return;
        }
        publishTurn();
    }

    private void publishTurn() {
        Phase phase = game.phase();
        if (phase != Phase.BET1 && phase != Phase.BET2 && phase != Phase.DRAW) {
            return;
        }
        int id = game.playerToAct();
        if (id == -1) {
            return;
        }
        int toCall = game.toCall(id);
        String key = phase + ":" + id + ":" + toCall;
        if (!key.equals(lastTurn)) {
            lastTurn = key;
            broadcast(ServerMessages.publicEvent(ref, "TURN",
                    "PLAYER", playerRef(id), "PHASE", phase.name(), "TO_CALL", Integer.toString(toCall)));
        }
    }

    private void publishShowdown() {
        for (PlayerView player : anyView().players()) {
            if (!player.folded() && !player.cards().isEmpty()) {
                broadcast(ServerMessages.publicEvent(ref, "SHOWDOWN",
                        "PLAYER", playerRef(player.id()),
                        "CARDS", CardCodes.encode(player.cards()),
                        "CATEGORY", HandEvaluator.evaluate(player.cards()).category().name()));
            }
        }
    }

    private void publishPayout() {
        List<String> winners = new ArrayList<>();
        for (Map.Entry<Integer, Integer> entry : game.payouts().entrySet()) {
            winners.add(playerRef(entry.getKey()) + ":" + entry.getValue());
        }
        List<String> stacks = new ArrayList<>();
        for (PlayerView player : anyView().players()) {
            stacks.add(playerRef(player.id()) + ":" + player.chips());
        }
        broadcast(ServerMessages.publicEvent(ref, "PAYOUT",
                "WINNERS", String.join(",", winners), "STACKS", String.join(",", stacks)));
    }

    private String endReason(List<Phase> history) {
        if (history.contains(Phase.SHOWDOWN)) {
            return "NORMAL";
        }
        return someoneLeftDuringHand ? "DISCONNECT" : "FOLDS";
    }

    /** The pot as it was right after the move; the engine has already emptied it if the move ended the hand. */
    private int potAfterMove() {
        int paidOut = 0;
        for (int amount : game.payouts().values()) {
            paidOut += amount;
        }
        return game.pot() + paidOut;
    }

    private void finish() {
        finished = true;
        for (Session seat : seats.values()) {
            seat.unbind();
        }
        seats.clear();
        server.remove(this);
    }

    // ----------------------------------------------------------- Helpers

    private static String playerRef(int engineId) {
        return "p" + (engineId + 1);
    }

    private GameView view(Session session) {
        return game.viewFor(session.engineId());
    }

    /** A view for reading public data (names, stacks, shown cards) after a showdown. */
    private GameView anyView() {
        int id = seats.isEmpty() ? 0 : seats.keySet().iterator().next();
        return game.viewFor(id);
    }

    private Message handMessage(Session session) {
        List<Card> own = List.of();
        for (PlayerView player : view(session).players()) {
            if (player.id() == session.engineId()) {
                own = player.cards();
            }
        }
        return ServerMessages.privateMessage(ref, session.playerRef(), "HAND", "CARDS", CardCodes.encode(own));
    }

    private void broadcast(Message message) {
        for (Session seat : seats.values()) {
            seat.send(message);
        }
    }

    private static ErrorCode codeFor(InvalidMoveException e) {
        if (e instanceof WrongPhaseException) {
            return ErrorCode.WRONG_PHASE;
        }
        if (e instanceof OutOfTurnException) {
            return ErrorCode.OUT_OF_TURN;
        }
        if (e instanceof InvalidBetException) {
            return ErrorCode.INVALID_BET;
        }
        if (e instanceof InsufficientChipsException) {
            return ErrorCode.INSUFFICIENT_CHIPS;
        }
        if (e instanceof IllegalDrawException) {
            return ErrorCode.ILLEGAL_DRAW;
        }
        return ErrorCode.INVALID_MOVE;
    }
}
