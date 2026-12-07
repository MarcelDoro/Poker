package server;

import protocol.LineFramer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ReadableByteChannel;
import java.util.function.Consumer;

/**
 * Reads a channel and hands over complete lines.
 *
 * <p><strong>Responsibility:</strong> The only place where bytes from the network enter the server. One read may
 * return a part of a line, a part of a multi-byte character, or several lines; none of that is decided here:
 * every chunk goes to the {@link LineFramer}, which keeps the unfinished end for the next chunk and returns only
 * complete lines.</p>
 *
 * <p><strong>Buffer:</strong> The buffer is emptied after every read ({@code flip}, frame, {@code clear}), so a
 * read always has room. The channel must be in blocking mode: there a read returns at least one byte or {@code -1}
 * at the end of the stream. (In non-blocking mode {@code 0} would mean "nothing yet", not the end, and the caller
 * would have to wait for readiness; this server does not use that mode.)</p>
 */
final class ChannelLines {

    private static final int BUFFER_BYTES = 1024;

    private ChannelLines() {
    }

    /**
     * Reads until the end of the stream and passes every complete line to the handler, in order.
     *
     * @param in      a channel in blocking mode
     * @param framer  keeps the bytes of the line that is not finished yet
     * @param handler receives one line at a time (without the line ending)
     * @throws IOException       if the channel fails or is closed while reading
     * @throws protocol.ProtocolException if a line is too long or is not valid UTF-8
     */
    static void read(ReadableByteChannel in, LineFramer framer, Consumer<String> handler) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(BUFFER_BYTES);
        while (in.read(buffer) != -1) {
            buffer.flip();
            for (String line : framer.feed(buffer)) {
                handler.accept(line);
            }
            buffer.clear();
        }
    }
}
