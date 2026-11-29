package exceptions;

/**
 * An action was sent in a phase that does not accept it.
 *
 * <p>The game state is never changed when this exception is thrown.</p>
 */
public class WrongPhaseException extends InvalidMoveException {

    /**
     * Creates the exception.
     *
     * @param message a human-readable reason, suitable for sending back to the client
     */
    public WrongPhaseException(String message) {
        super(message);
    }
}
