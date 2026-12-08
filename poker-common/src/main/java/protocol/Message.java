package protocol;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One protocol line: {@code GAME PLAYER ACTION [KEY=VALUE ...]}.
 *
 * <p>This class knows the grammar only. It does not know which actions exist or what the values mean; that is
 * {@link Request} for client commands. It never looks at a game, so a syntactically correct message can still be
 * rejected later by the server.</p>
 *
 * <p>The line is written without the final LF; the transport adds it. A message longer than
 * {@value #MAX_LINE_BYTES} bytes cannot be created or parsed.</p>
 *
 * <p><strong>Mutability:</strong> Immutable. The parameters keep the order in which they were given.</p>
 *
 * @param game   {@code -} or a game id such as {@code g1}
 * @param player {@code -} or a player id such as {@code p2}
 * @param action upper-case action name
 * @param params parameters in order, keys upper case, values without spaces
 */
public record Message(String game, String player, String action, Map<String, String> params) {

    /** Longest allowed line in bytes, not counting the LF. */
    public static final int MAX_LINE_BYTES = 200;

    /**
     * Creates a message.
     *
     * @throws IllegalArgumentException if a field breaks the grammar or the line would be too long
     */
    public Message {
        Objects.requireNonNull(game);
        Objects.requireNonNull(player);
        Objects.requireNonNull(action);
        if (!Syntax.isGameField(game)) {
            throw new IllegalArgumentException("Bad game id: " + game);
        }
        if (!Syntax.isPlayerField(player)) {
            throw new IllegalArgumentException("Bad player id: " + player);
        }
        if (!Syntax.isWord(action)) {
            throw new IllegalArgumentException("Bad action: " + action);
        }
        params = freeze(params);
        if (render(game, player, action, params).getBytes(StandardCharsets.UTF_8).length > MAX_LINE_BYTES) {
            throw new IllegalArgumentException("A message may have at most " + MAX_LINE_BYTES + " bytes");
        }
    }

    /**
     * Returns the value of a parameter.
     *
     * @param key parameter name
     * @return the value, or null if the message has no such parameter
     */
    public String param(String key) {
        return params.get(key);
    }

    /**
     * Tells whether a parameter is present.
     *
     * @param key parameter name
     * @return true if the message has the parameter
     */
    public boolean has(String key) {
        return params.containsKey(key);
    }

    /**
     * Writes the message as one line, without the final LF.
     *
     * @return the line
     */
    public String encode() {
        return render(game, player, action, params);
    }

    /**
     * Reads one line (without the final LF).
     *
     * <p>Order of checks: length, forbidden characters, field structure, ids, action name, then the parameters
     * one by one (structure, key, duplicate).</p>
     *
     * @param line the text of one line
     * @return the message
     * @throws ProtocolException with {@link ErrorCode#LINE_TOO_LONG}, {@link ErrorCode#BAD_SYNTAX},
     *                           {@link ErrorCode#BAD_ID}, {@link ErrorCode#UNKNOWN_ACTION},
     *                           {@link ErrorCode#UNKNOWN_PARAMETER} or {@link ErrorCode#DUPLICATE_PARAMETER}
     */
    public static Message parse(String line) {
        if (line == null) {
            throw new ProtocolException(ErrorCode.BAD_SYNTAX, "no line");
        }
        if (line.getBytes(StandardCharsets.UTF_8).length > MAX_LINE_BYTES) {
            throw new ProtocolException(ErrorCode.LINE_TOO_LONG, "more than " + MAX_LINE_BYTES + " bytes");
        }
        for (int i = 0; i < line.length(); i++) {
            if (Syntax.isOddCharacter(line.charAt(i))) {
                throw new ProtocolException(ErrorCode.BAD_SYNTAX, "control or whitespace character other than a space");
            }
        }
        String[] fields = line.split(" ", -1);
        for (String field : fields) {
            if (field.isEmpty()) {
                throw new ProtocolException(ErrorCode.BAD_SYNTAX, "empty field; separate fields with single spaces");
            }
        }
        if (fields.length < 3) {
            throw new ProtocolException(ErrorCode.BAD_SYNTAX, "expected GAME PLAYER ACTION");
        }
        if (!Syntax.isGameField(fields[0])) {
            throw new ProtocolException(ErrorCode.BAD_ID, "bad game id: " + fields[0]);
        }
        if (!Syntax.isPlayerField(fields[1])) {
            throw new ProtocolException(ErrorCode.BAD_ID, "bad player id: " + fields[1]);
        }
        if (!Syntax.isWord(fields[2])) {
            throw new ProtocolException(ErrorCode.UNKNOWN_ACTION, "unknown action: " + fields[2]);
        }
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 3; i < fields.length; i++) {
            String field = fields[i];
            int equals = field.indexOf('=');
            if (equals <= 0 || equals == field.length() - 1) {
                throw new ProtocolException(ErrorCode.BAD_SYNTAX, "parameter must be KEY=VALUE: " + field);
            }
            String key = field.substring(0, equals);
            String value = field.substring(equals + 1);
            if (value.indexOf('=') >= 0) {
                throw new ProtocolException(ErrorCode.BAD_SYNTAX, "a value must not contain '=': " + field);
            }
            if (!Syntax.isWord(key)) {
                throw new ProtocolException(ErrorCode.UNKNOWN_PARAMETER, "unknown parameter: " + key);
            }
            if (params.put(key, value) != null) {
                throw new ProtocolException(ErrorCode.DUPLICATE_PARAMETER, "duplicate parameter: " + key);
            }
        }
        return new Message(fields[0], fields[1], fields[2], params);
    }

    /**
     * Validates the parameters and returns an immutable copy of them.
     *
     * <p>The copy keeps the order of the given parameters. Because it is a separate map, later changes to the
     * caller's map do not affect the message. This is what makes {@code Message} really immutable.</p>
     *
     * @param params the parameters given by the caller
     * @return an unmodifiable copy of {@code params} in the same order
     * @throws IllegalArgumentException if a key is not a valid word or a value breaks the protocol syntax
     */
    private static Map<String, String> freeze(Map<String, String> params) {
        Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!Syntax.isWord(entry.getKey())) {
                throw new IllegalArgumentException("Bad key: " + entry.getKey());
            }
            if (!Syntax.isValue(entry.getValue())) {
                throw new IllegalArgumentException("Bad value for " + entry.getKey() + ": " + entry.getValue());
            }
            copy.put(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(copy);
    }

    private static String render(String game, String player, String action, Map<String, String> params) {
        StringBuilder line = new StringBuilder();
        line.append(game).append(' ').append(player).append(' ').append(action);
        for (Map.Entry<String, String> entry : params.entrySet()) {
            line.append(' ').append(entry.getKey()).append('=').append(entry.getValue());
        }
        return line.toString();
    }
}
