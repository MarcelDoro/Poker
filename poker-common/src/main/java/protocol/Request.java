package protocol;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A client command that is well-formed: a known action, correct ids for it, and parameters of the right
 * names, types and ranges.
 *
 * <p><strong>Responsibility:</strong> Syntax and types only. It does not know the phase, whose turn it is, or
 * whether a draw index is a duplicate; those checks belong to the server and the game engine. Whether the ids match
 * the connection is also the server's job.</p>
 *
 * <p>Every instance is valid: the constructor applies the same checks as {@link #parse}, so a request cannot be
 * built in a wrong state. Checks run in this order: ids, unknown parameters, missing parameters, values.</p>
 *
 * <p><strong>Mutability:</strong> Immutable.</p>
 *
 * @param action the action
 * @param game   {@code -} or a game id, as the action requires
 * @param player {@code -} or a player id, as the action requires
 * @param params parameters, in the order they were written
 */
public record Request(ClientAction action, String game, String player, Map<String, String> params) {

    /** Fewest players in a game. */
    public static final int MIN_PLAYERS = 2;
    /** Most players in a game. */
    public static final int MAX_PLAYERS = 4;
    /** Longest player name, in characters. */
    public static final int MAX_NAME_LENGTH = 20;

    /**
     * Creates a request.
     *
     * @throws ProtocolException if the request is not valid for the action
     */
    public Request {
        Objects.requireNonNull(action);
        Objects.requireNonNull(game);
        Objects.requireNonNull(player);
        Objects.requireNonNull(params);
        check(action, game, player, params);
        params = new Message(game, player, action.name(), params).params();
    }

    /**
     * Reads one line (without the final LF) as a client command.
     *
     * @param line the text of one line
     * @return the request
     * @throws ProtocolException if the line is not a valid client command; the code says why
     */
    public static Request parse(String line) {
        Message message = Message.parse(line);
        ClientAction action;
        try {
            action = ClientAction.valueOf(message.action());
        } catch (IllegalArgumentException e) {
            throw new ProtocolException(ErrorCode.UNKNOWN_ACTION, "unknown action: " + message.action());
        }
        return new Request(action, message.game(), message.player(), message.params());
    }

    // ------------------------------------------------------------ Building

    /**
     * Builds {@code - - HELLO VERSION=n}.
     *
     * @param version protocol version, at least 1
     * @return the request
     */
    public static Request hello(int version) {
        return new Request(ClientAction.HELLO, "-", "-", singleton("VERSION", Integer.toString(version)));
    }

    /**
     * Builds {@code - - CREATE NAME=... [PLAYERS=n]}.
     *
     * @param name    player name
     * @param players number of players, or null to use the server's default
     * @return the request
     */
    public static Request create(String name, Integer players) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("NAME", name);
        if (players != null) {
            params.put("PLAYERS", players.toString());
        }
        return new Request(ClientAction.CREATE, "-", "-", params);
    }

    /**
     * Builds {@code gN - JOIN NAME=...}.
     *
     * @param game game id such as {@code g1}
     * @param name player name
     * @return the request
     */
    public static Request join(String game, String name) {
        return new Request(ClientAction.JOIN, game, "-", singleton("NAME", name));
    }

    /**
     * Builds a command without parameters (START, CHECK, BET, CALL, RAISE, FOLD, STATUS, LEAVE, QUIT).
     *
     * @param action the action
     * @param game   game id
     * @param player player id
     * @return the request
     */
    public static Request command(ClientAction action, String game, String player) {
        return new Request(action, game, player, Map.of());
    }

    /**
     * Builds {@code gN pN DRAW CARDS=...}.
     *
     * @param game    game id
     * @param player  player id
     * @param indices positions of the cards to exchange; empty means none
     * @return the request
     */
    public static Request draw(String game, String player, List<Integer> indices) {
        String cards = indices.isEmpty() ? "-" : String.join(",", indices.stream().map(String::valueOf).toList());
        return new Request(ClientAction.DRAW, game, player, singleton("CARDS", cards));
    }

    // ------------------------------------------------------------- Reading

    /**
     * Returns the player name of a CREATE or JOIN.
     *
     * @return the name
     */
    public String name() {
        return require("NAME");
    }

    /**
     * Returns the protocol version of a HELLO.
     *
     * @return the version
     */
    public int version() {
        return Integer.parseInt(require("VERSION"));
    }

    /**
     * Returns the number of players of a CREATE.
     *
     * @param defaultPlayers used when the command has no {@code PLAYERS}
     * @return the number of players
     */
    public int players(int defaultPlayers) {
        String value = params.get("PLAYERS");
        return value == null ? defaultPlayers : Integer.parseInt(value);
    }

    /**
     * Returns the card positions of a DRAW. Duplicates and positions above 4 are not rejected here; the game
     * engine does that.
     *
     * @return the positions in the order written; empty for {@code CARDS=-}
     */
    public List<Integer> drawIndices() {
        return indices(require("CARDS"));
    }

    /**
     * Returns the message form of this request.
     *
     * @return the same data as a generic message
     */
    public Message toMessage() {
        return new Message(game, player, action.name(), params);
    }

    /**
     * Writes the request as one line, without the final LF.
     *
     * @return the line
     */
    public String encode() {
        return toMessage().encode();
    }

    // ---------------------------------------------------------- Validation

    private String require(String key) {
        String value = params.get(key);
        if (value == null) {
            throw new IllegalStateException(action + " has no " + key);
        }
        return value;
    }

    private static Map<String, String> singleton(String key, String value) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(key, value);
        return params;
    }

    /**
     * Checks that a request is valid for its action, and throws if it is not.
     *
     * <p>The checks run in the order and stop at the first problem</p>
     *
     * <p>It checks the form of the request only. Whether the game exists, whether it is the player's turn or whether
     * a draw index is repeated is decided later by the server and the game engine.</p>
     *
     * @param action the client action
     * @param game   the game id from the line, {@code -} or such as {@code g1}
     * @param player the player id from the line, {@code -} or such as {@code p2}
     * @param params the parameters of the request
     * @throws ProtocolException with {@link ErrorCode#BAD_ID} if an id is malformed or not allowed for the action,
     *                           {@link ErrorCode#UNKNOWN_PARAMETER} if the action does not take a parameter,
     *                           {@link ErrorCode#MISSING_PARAMETER} if a required parameter is absent, or the
     *                           code for a bad value if a value is out of range or has the wrong form
     */
    private static void check(ClientAction action, String game, String player, Map<String, String> params) {
        if (!Syntax.isGameField(game)) {
            throw new ProtocolException(ErrorCode.BAD_ID, "bad game id: " + game);
        }
        if (!Syntax.isPlayerField(player)) {
            throw new ProtocolException(ErrorCode.BAD_ID, "bad player id: " + player);
        }
        if (!action.idRule().accepts(game, player)) {
            throw new ProtocolException(ErrorCode.BAD_ID, "ids " + game + " " + player + " are not allowed for " + action);
        }
        for (String key : params.keySet()) {
            if (!action.accepts(key)) {
                throw new ProtocolException(ErrorCode.UNKNOWN_PARAMETER, action + " does not take " + key);
            }
        }
        for (String key : action.required()) {
            if (!params.containsKey(key)) {
                throw new ProtocolException(ErrorCode.MISSING_PARAMETER, action + " needs " + key);
            }
        }
        for (Map.Entry<String, String> entry : params.entrySet()) {
            checkValue(entry.getKey(), entry.getValue());
        }
    }

    private static void checkValue(String key, String value) {
        switch (key) {
            case "VERSION" -> {
                if (number(key, value) < 1) {
                    throw badValue(key, value);
                }
            }
            case "PLAYERS" -> {
                int players = number(key, value);
                if (players < MIN_PLAYERS || players > MAX_PLAYERS) {
                    throw badValue(key, value);
                }
            }
            case "NAME" -> checkName(value);
            case "CARDS" -> indices(value);
            default -> throw new IllegalStateException("no rule for " + key);
        }
    }

    private static void checkName(String name) {
        int length = name.codePointCount(0, name.length());
        if (length < 1 || length > MAX_NAME_LENGTH) {
            throw badValue("NAME", name);
        }
        name.codePoints().forEach(cp -> {
            if (!Character.isLetterOrDigit(cp) && cp != '_' && cp != '-') {
                throw badValue("NAME", name);
            }
        });
    }

    /** Reads {@code -} or a comma-separated list of non-negative numbers. */
    private static List<Integer> indices(String value) {
        if ("-".equals(value)) {
            return List.of();
        }
        List<Integer> result = new ArrayList<>();
        for (String part : value.split(",", -1)) {
            result.add(number("CARDS", part));
        }
        return List.copyOf(result);
    }

    /** A canonical non-negative integer: {@code 0} or digits without a leading zero, at most 9 digits. */
    private static int number(String key, String text) {
        if (!text.matches("0|[1-9][0-9]{0,8}")) {
            throw badValue(key, text);
        }
        return Integer.parseInt(text);
    }

    private static ProtocolException badValue(String key, String value) {
        return new ProtocolException(ErrorCode.BAD_VALUE, "bad value for " + key + ": " + value);
    }
}
