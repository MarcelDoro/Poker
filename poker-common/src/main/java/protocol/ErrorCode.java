package protocol;

/**
 * Error codes of the protocol, as they appear in {@code ERR CODE=...}.
 *
 * <p>The first group is raised by the parser and the framing, the rest by the server and the game engine.
 * The parser never raises a code that depends on the state of a game.</p>
 */
public enum ErrorCode {
    // Syntax: found by the parser and the line framing, no game state involved.
    /** The line is not built as {@code GAME PLAYER ACTION [KEY=VALUE ...]}. */
    BAD_SYNTAX,
    /** The line is longer than {@link Message#MAX_LINE_BYTES} bytes. */
    LINE_TOO_LONG,
    /** A game or player id is malformed, or not allowed for this action. */
    BAD_ID,
    /** The action is not in the dictionary. */
    UNKNOWN_ACTION,
    /** A required parameter is absent. */
    MISSING_PARAMETER,
    /** A parameter the action does not accept. */
    UNKNOWN_PARAMETER,
    /** The same parameter appears twice. */
    DUPLICATE_PARAMETER,
    /** A parameter has the wrong type or is outside its range. */
    BAD_VALUE,

    // Session and lobby: decided by the server.
    /** A command other than HELLO came before the handshake. */
    HELLO_REQUIRED,
    /** HELLO was sent twice. */
    ALREADY_GREETED,
    /** The protocol version in HELLO is not supported. */
    UNSUPPORTED_VERSION,
    /** The command needs a seat and the client has none. */
    NOT_JOINED,
    /** The client already has a seat. */
    ALREADY_JOINED,
    /** The game or player id does not match the connection. */
    WRONG_IDENTITY,
    /** No game has this id. */
    GAME_NOT_FOUND,
    /** The game has no free seat. */
    GAME_FULL,
    /** The server cannot take another game. */
    SERVER_FULL,
    /** Only the initiator may do this. */
    NOT_AUTHORIZED,
    /** START before all seats are taken. */
    NOT_ENOUGH_PLAYERS,

    // Game rules: they come from the engine exceptions.
    /** Not allowed in the current phase. */
    WRONG_PHASE,
    /** It is not the player's turn. */
    OUT_OF_TURN,
    /** The betting move is not legal now. */
    INVALID_BET,
    /** The player cannot pay for the move. */
    INSUFFICIENT_CHIPS,
    /** Too many cards, a duplicate or an out-of-range position. */
    ILLEGAL_DRAW,
    /** Any other rejected request. */
    INVALID_MOVE
}
