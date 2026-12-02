package protocol;

import java.util.Objects;

/**
 * A received line is not acceptable. Carries the {@link ErrorCode} to put in the {@code ERR} reply.
 *
 * <p>It means a syntax or framing problem, never "valid command at the wrong time": that is decided later by the
 * server and the game engine.</p>
 */
public final class ProtocolException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** The code for the reply. */
    private final ErrorCode code;

    /**
     * Creates the exception.
     *
     * @param code   the error code for the reply
     * @param detail explanation for logs and people; not sent as a parameter
     */
    public ProtocolException(ErrorCode code, String detail) {
        super(code + ": " + detail);
        this.code = Objects.requireNonNull(code);
    }

    /**
     * Returns the error code.
     *
     * @return the code for the {@code ERR} reply
     */
    public ErrorCode code() {
        return code;
    }
}
