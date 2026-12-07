package client;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the client knows about its own seat: the game and player ids from WELCOME and the names of the players.
 *
 * <p><strong>Responsibility:</strong> The server does not repeat the ids a user would have to type, so the client
 * keeps them and puts them in every command. The state is written by the network loop and read by the keyboard
 * loop, so every method is synchronized.</p>
 */
final class ClientState {

    private String game;
    private String player;
    private final Map<String, String> names = new LinkedHashMap<>();

    /** Remembers the seat given by WELCOME. */
    synchronized void seated(String gameId, String playerId) {
        this.game = gameId;
        this.player = playerId;
    }

    /** Forgets the seat and the names: the game is over or the player left. */
    synchronized void left() {
        game = null;
        player = null;
        names.clear();
    }

    /** Tells whether the client has a seat in a game. */
    synchronized boolean isSeated() {
        return game != null;
    }

    /** Returns the id of the game, or null. */
    synchronized String game() {
        return game;
    }

    /** Returns the id of the own player, or null. */
    synchronized String player() {
        return player;
    }

    /** Remembers the name of a player. */
    synchronized void name(String playerId, String name) {
        names.put(playerId, name);
    }

    /** Returns the name of a player, or the id if the name is not known. */
    synchronized String nameOf(String playerId) {
        return names.getOrDefault(playerId, playerId);
    }

    /** Tells whether the id is the own player. */
    synchronized boolean isMe(String playerId) {
        return player != null && player.equals(playerId);
    }
}
