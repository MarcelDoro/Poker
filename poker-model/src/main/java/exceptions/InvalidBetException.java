package exceptions;

/**
 * A betting action is not legal in the current betting state.
 *
 * <p>The game state is never changed when this exception is thrown.</p>
 */
public class InvalidBetException extends InvalidMoveException {

    /**
     * Creates the exception.
     *
     * @param message a human-readable reason, suitable for sending back to the client
     */
    public InvalidBetException(String message) {
        super(message);
    }
}
