package exceptions;

/**
 * A player cannot afford the chips an action requires.
 *
 * <p>The game state is never changed when this exception is thrown.</p>
 */
public class InsufficientChipsException extends InvalidMoveException {

    /**
     * Creates the exception.
     *
     * @param message a human-readable reason, suitable for sending back to the client
     */
    public InsufficientChipsException(String message) {
        super(message);
    }
}
