package protocol;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds the messages the server sends. Each factory fixes who may receive the message through the PLAYER field:
 * {@code -} for a public event, a player id for a private message.
 *
 * <p>The factories only build text. The server decides when to send what and to whom.</p>
 */
public final class ServerMessages {

    private ServerMessages() {
    }

    /**
     * Builds {@code gN pN WELCOME GAME=gN PLAYER=pN}, the private answer that seats a player.
     *
     * @param game   game id
     * @param player player id
     * @return the message
     */
    public static Message welcome(String game, String player) {
        requireId(game, "game");
        requireId(player, "player");
        Map<String, String> params = new LinkedHashMap<>();
        params.put("GAME", game);
        params.put("PLAYER", player);
        return new Message(game, player, "WELCOME", params);
    }

    /**
     * Builds the private {@code OK ACTION=...} answer to an accepted command.
     *
     * @param game   game id, or {@code -} before a game exists
     * @param player player id of the sender, or {@code -} before ids exist
     * @param action the accepted action
     * @return the message
     */
    public static Message ok(String game, String player, ClientAction action) {
        return new Message(game, player, "OK", one("ACTION", action.name()));
    }

    /**
     * Builds the private {@code ERR CODE=...} answer to a rejected command.
     *
     * @param game   game id, or {@code -} before a game exists
     * @param player player id of the sender, or {@code -} before ids exist
     * @param code   why the command was rejected
     * @return the message
     */
    public static Message error(String game, String player, ErrorCode code) {
        return new Message(game, player, "ERR", one("CODE", code.name()));
    }

    /**
     * Builds an event for every player in the game (PLAYER is {@code -}).
     *
     * @param game      game id
     * @param action    event name
     * @param keyValues parameters as key, value, key, value, ...
     * @return the message
     */
    public static Message publicEvent(String game, String action, String... keyValues) {
        requireId(game, "game");
        return new Message(game, "-", action, pairs(keyValues));
    }

    /**
     * Builds a message for one player only (PLAYER is that player's id).
     *
     * @param game      game id
     * @param player    the only recipient
     * @param action    message name
     * @param keyValues parameters as key, value, key, value, ...
     * @return the message
     */
    public static Message privateMessage(String game, String player, String action, String... keyValues) {
        requireId(game, "game");
        requireId(player, "player");
        return new Message(game, player, action, pairs(keyValues));
    }

    private static void requireId(String id, String what) {
        if ("-".equals(id)) {
            throw new IllegalArgumentException("A real " + what + " id is required");
        }
    }

    private static Map<String, String> one(String key, String value) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(key, value);
        return params;
    }

    private static Map<String, String> pairs(String[] keyValues) {
        if (keyValues.length % 2 != 0) {
            throw new IllegalArgumentException("Parameters must come as key, value pairs");
        }
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            if (params.put(keyValues[i], keyValues[i + 1]) != null) {
                throw new IllegalArgumentException("Duplicate parameter: " + keyValues[i]);
            }
        }
        return params;
    }
}
