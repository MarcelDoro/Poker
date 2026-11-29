package exceptions;

/**
 * A card exchange broke the rules (too many cards, duplicate or out-of-range index).
 *
 * <p>The game state is never changed when this exception is thrown.</p>
 */
public class IllegalDrawException extends InvalidMoveException {

    /**
     * Creates the exception.
     *
     * @param message a human-readable reason, suitable for sending back to the client
     */
    public IllegalDrawException(String message) {
        super(message);
    }
}
