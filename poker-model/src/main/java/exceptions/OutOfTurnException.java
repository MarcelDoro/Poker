package exceptions;

/**
 * A player tried to act when it was not their turn.
 *
 * <p>The game state is never changed when this exception is thrown.</p>
 */
public class OutOfTurnException extends InvalidMoveException {

    /**
     * Creates the exception.
     *
     * @param message a human-readable reason, suitable for sending back to the client
     */
    public OutOfTurnException(String message) {
        super(message);
    }
}
