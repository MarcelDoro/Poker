package exceptions;

/**
 * Base class of all rejected moves: the move is well formed but not allowed in the current state.
 *
 * <p>The game state is never changed when this exception is thrown.</p>
 */
public class InvalidMoveException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message a human-readable reason, suitable for sending back to the client
     */
    public InvalidMoveException(String message) {
        super(message);
    }
}
