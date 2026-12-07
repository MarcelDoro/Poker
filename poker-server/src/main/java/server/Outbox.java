package server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * The one ordered sender of a connection.
 *
 * <p><strong>Responsibility:</strong> Lines are put in a queue by any thread and written to the socket by a
 * single writer task, so lines reach the client in the order they were queued, and a slow socket never blocks
 * the thread that queued them (for example one holding a game's lock).</p>
 *
 * <p><strong>Slow or dead clients:</strong> {@link #send} never blocks. If the queue is full, the client is too
 * slow: the connection is aborted and queued lines are dropped. A write error ends the writer, which stops the
 * connection as well.</p>
 *
 * <p>{@code onStop} is called once when the writer ends (normally closing the socket), and also on abort; it must
 * be safe to call more than once.</p>
 */
final class Outbox {

    private static final String CLOSE = new String("<close>");

    private final WritableByteChannel out;
    private final BlockingQueue<String> queue;
    private final Runnable onStop;
    private volatile boolean stopping;

    /**
     * Creates the outbox. Call {@link #run} on a thread of its own to start writing.
     *
     * @param out      the channel lines are written to
     * @param capacity how many lines may wait before the client counts as too slow
     * @param onStop   called when sending ends for any reason
     */
    Outbox(WritableByteChannel out, int capacity, Runnable onStop) {
        this.out = out;
        this.queue = new ArrayBlockingQueue<>(capacity);
        this.onStop = onStop;
    }

    /**
     * Queues a line (without LF). Never blocks.
     *
     * @return false if the line was not queued because the outbox is closing or the client was too slow
     */
    boolean send(String line) {
        if (stopping) {
            return false;
        }
        if (queue.offer(line)) {
            return true;
        }
        abort();
        return false;
    }

    /** Sends everything queued so far, then stops. Lines sent afterwards are refused. */
    void closeAfterFlush() {
        if (stopping) {
            return;
        }
        stopping = true;
        if (!queue.offer(CLOSE)) {
            abort();
        }
    }

    /** Stops at once and drops queued lines. */
    void abort() {
        stopping = true;
        queue.clear();
        queue.offer(CLOSE);
        onStop.run();
    }

    /**
     * Writes the whole buffer. A channel may accept only a part of it in one call (a partial write), so the call is
     * repeated for the bytes that are left. The channel is in blocking mode, where a write waits until at least one
     * byte is accepted; this is the place that makes sure no byte of a line is lost.
     */
    private void writeFully(ByteBuffer bytes) throws IOException {
        while (bytes.hasRemaining()) {
            out.write(bytes);
        }
    }

    /** The writer: takes lines in order and writes them until closed or a write fails. */
    void run() {
        try {
            while (true) {
                String line = queue.take();
                if (line.equals(CLOSE)) {
                    break;
                }
                writeFully(ByteBuffer.wrap((line + "\n").getBytes(StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            // the client is gone or the socket was closed: stop below
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            stopping = true;
            onStop.run();
        }
    }
}
