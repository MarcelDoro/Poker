package protocol;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Cuts a stream of bytes into lines, because TCP delivers a stream and not messages.
 *
 * <p>Bytes are collected until LF and only a complete line is decoded as UTF-8. So a line can arrive in any
 * number of pieces, several lines can arrive in one piece, and a multi-byte character split between two reads is
 * put back together correctly. The end of an incomplete line stays in the buffer for the next call.</p>
 *
 * <p>A CR directly before the LF is dropped, so a client that sends CRLF (for example telnet) works. A line may
 * have at most {@link Message#MAX_LINE_BYTES} bytes without the line ending.</p>
 *
 * <p><strong>Errors are final:</strong> a line that is too long or is not valid UTF-8 throws a
 * {@link ProtocolException}, and the framer cannot find the start of the next line afterwards. After that it must
 * be dropped and the connection closed; further calls throw {@link IllegalStateException}.</p>
 *
 * <p>Not thread-safe: one framer per connection, used by the thread that reads it.</p>
 */
public final class LineFramer {

    private static final int CAPACITY = Message.MAX_LINE_BYTES + 1; // room for a CR before the LF

    private final byte[] buffer = new byte[CAPACITY];
    private int size;
    private boolean failed;

    /** Creates an empty framer for one connection. */
    public LineFramer() {
    }

    /**
     * Adds bytes and returns the lines they complete.
     *
     * @param data   bytes read from the connection
     * @param offset first byte to use
     * @param length number of bytes to use
     * @return complete lines without the line ending, in order; possibly empty
     * @throws ProtocolException     with {@link ErrorCode#LINE_TOO_LONG} or {@link ErrorCode#BAD_SYNTAX}
     *                               (invalid UTF-8); the framer is unusable afterwards
     * @throws IllegalStateException if an earlier call failed
     */
    public List<String> feed(byte[] data, int offset, int length) {
        if (failed) {
            throw new IllegalStateException("The framer failed earlier; close the connection");
        }
        List<String> lines = new ArrayList<>();
        for (int i = offset; i < offset + length; i++) {
            byte b = data[i];
            if (b == '\n') {
                lines.add(finishLine());
            } else {
                if (size == CAPACITY) {
                    throw fail(new ProtocolException(ErrorCode.LINE_TOO_LONG,
                            "no line ending within " + Message.MAX_LINE_BYTES + " bytes"));
                }
                buffer[size++] = b;
            }
        }
        return lines;
    }

    /**
     * Adds all remaining bytes of a buffer (for example one filled by a channel read) and returns the lines they
     * complete. The buffer is consumed.
     *
     * @param source the bytes to add
     * @return complete lines, as for {@link #feed(byte[], int, int)}
     */
    public List<String> feed(ByteBuffer source) {
        byte[] bytes = new byte[source.remaining()];
        source.get(bytes);
        return feed(bytes, 0, bytes.length);
    }

    /**
     * Adds bytes and returns the lines they complete.
     *
     * @param data bytes read from the connection
     * @return complete lines, as for {@link #feed(byte[], int, int)}
     */
    public List<String> feed(byte[] data) {
        return feed(data, 0, data.length);
    }

    /**
     * Returns how many bytes of an unfinished line are being held.
     *
     * @return the number of buffered bytes
     */
    public int pendingBytes() {
        return size;
    }

    private String finishLine() {
        int length = size;
        size = 0;
        if (length > 0 && buffer[length - 1] == '\r') {
            length--;
        }
        if (length > Message.MAX_LINE_BYTES) {
            throw fail(new ProtocolException(ErrorCode.LINE_TOO_LONG,
                    "more than " + Message.MAX_LINE_BYTES + " bytes"));
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(buffer, 0, length))
                    .toString();
        } catch (CharacterCodingException e) {
            throw fail(new ProtocolException(ErrorCode.BAD_SYNTAX, "the line is not valid UTF-8"));
        }
    }

    private ProtocolException fail(ProtocolException error) {
        failed = true;
        return error;
    }
}
