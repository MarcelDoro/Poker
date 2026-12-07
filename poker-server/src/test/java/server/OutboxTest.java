package server;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The ordered sender: order, flushing on close, and a slow or broken client. */
class OutboxTest {

    private static Thread start(Outbox outbox) {
        Thread writer = new Thread(outbox::run);
        writer.setDaemon(true);
        writer.start();
        return writer;
    }

    @Test
    void linesAreWrittenInTheOrderTheyWereQueued() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        AtomicInteger stops = new AtomicInteger();
        Outbox outbox = new Outbox(Channels.newChannel(out), 100, stops::incrementAndGet);
        Thread writer = start(outbox);

        for (int i = 0; i < 50; i++) {
            assertTrue(outbox.send("line" + i));
        }
        outbox.closeAfterFlush();
        writer.join(5000);

        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < 50; i++) {
            expected.append("line").append(i).append('\n');
        }
        assertEquals(expected.toString(), out.toString(StandardCharsets.UTF_8));
        assertTrue(stops.get() >= 1, "the connection must be stopped when the writer ends");
    }

    @Test
    void closeAfterFlushWritesEverythingQueuedBeforeIt() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Outbox outbox = new Outbox(Channels.newChannel(out), 10, () -> { });
        Thread writer = start(outbox);

        outbox.send("ERR one");
        outbox.send("ERR two");
        outbox.closeAfterFlush();
        writer.join(5000);

        assertEquals("ERR one\nERR two\n", out.toString(StandardCharsets.UTF_8));
    }

    @Test
    void nothingCanBeQueuedAfterClosing() throws Exception {
        Outbox outbox = new Outbox(Channels.newChannel(new ByteArrayOutputStream()), 10, () -> { });
        Thread writer = start(outbox);

        outbox.closeAfterFlush();
        writer.join(5000);

        assertFalse(outbox.send("late"));
    }

    @Test
    void multiByteTextIsWrittenAsUtf8() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Outbox outbox = new Outbox(Channels.newChannel(out), 10, () -> { });
        Thread writer = start(outbox);

        outbox.send("g1 - PLAYER_JOINED PLAYER=p1 NAME=Zażółć");
        outbox.closeAfterFlush();
        writer.join(5000);

        assertEquals("g1 - PLAYER_JOINED PLAYER=p1 NAME=Zażółć\n", out.toString(StandardCharsets.UTF_8));
    }

    /** A client that never reads: its socket stays full, so writing blocks until released. */
    private static final class StalledStream extends OutputStream {
        final CountDownLatch release = new CountDownLatch(1);

        @Override
        public void write(int b) throws IOException {
            write(new byte[] {(byte) b}, 0, 1);
        }

        @Override
        public void write(byte[] data, int offset, int length) throws IOException {
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
        }
    }

    @Test
    void aClientThatNeverReadsDoesNotBlockTheSenderAndIsDropped() throws Exception {
        StalledStream stream = new StalledStream();
        CountDownLatch stopped = new CountDownLatch(1);
        Outbox outbox = new Outbox(Channels.newChannel(stream), 4, stopped::countDown);
        Thread writer = start(outbox);

        long begin = System.nanoTime();
        boolean refused = false;
        for (int i = 0; i < 50; i++) {
            if (!outbox.send("line" + i)) {
                refused = true;
            }
        }
        long millis = (System.nanoTime() - begin) / 1_000_000;

        assertTrue(millis < 2000, "sending must not wait for the slow client (took " + millis + " ms)");
        assertTrue(refused, "a full queue must be refused");
        assertEquals(0L, stopped.getCount());                 // the connection was stopped
        assertFalse(outbox.send("more"));

        stream.release.countDown();
        writer.join(5000);
        assertFalse(writer.isAlive());
    }

    @Test
    void aWriteErrorStopsTheOutbox() throws Exception {
        OutputStream broken = new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("connection reset");
            }
        };
        CountDownLatch stopped = new CountDownLatch(1);
        Outbox outbox = new Outbox(Channels.newChannel(broken), 10, stopped::countDown);
        Thread writer = start(outbox);

        outbox.send("a");
        assertTrue(stopped.await(5, TimeUnit.SECONDS), "the writer must stop after a write error");
        writer.join(5000);

        assertFalse(outbox.send("b"));
    }

    @Test
    void abortDropsQueuedLinesAndStops() throws Exception {
        StalledStream stream = new StalledStream();
        CountDownLatch stopped = new CountDownLatch(1);
        Outbox outbox = new Outbox(Channels.newChannel(stream), 10, stopped::countDown);
        Thread writer = start(outbox);
        outbox.send("a");
        outbox.send("b");

        outbox.abort();

        assertEquals(0L, stopped.getCount());
        assertFalse(outbox.send("c"));
        stream.release.countDown();
        writer.join(5000);
        assertFalse(writer.isAlive());
    }

    /** A transport that accepts only a few bytes per call, as a full socket buffer does. */
    private static final class TrickleChannel implements WritableByteChannel {
        private final ByteArrayOutputStream received = new ByteArrayOutputStream();
        private final int[] limits;
        private int call;

        TrickleChannel(int... limits) {
            this.limits = limits;
        }

        @Override
        public int write(ByteBuffer source) {
            int limit = limits[call++ % limits.length];
            int count = Math.min(limit, source.remaining());
            byte[] part = new byte[count];
            source.get(part);
            received.write(part, 0, count);
            return count;
        }

        @Override
        public boolean isOpen() {
            return true;
        }

        @Override
        public void close() {
        }
    }

    @Test
    void aTransportThatAcceptsThreeBytesPerCallStillGetsEveryByteInOrder() throws Exception {
        TrickleChannel channel = new TrickleChannel(3);
        Outbox outbox = new Outbox(channel, 10, () -> { });
        Thread writer = start(outbox);

        outbox.send("g1 - PLAYER_JOINED PLAYER=p1 NAME=Zażółć");
        outbox.send("g1 - PHASE NAME=DRAW");
        outbox.closeAfterFlush();
        writer.join(5000);

        assertEquals("g1 - PLAYER_JOINED PLAYER=p1 NAME=Zażółć\ng1 - PHASE NAME=DRAW\n",
                channel.received.toString(StandardCharsets.UTF_8));
    }

    @Test
    void aTransportThatSometimesAcceptsNothingLosesNoBytes() throws Exception {
        TrickleChannel channel = new TrickleChannel(0, 2, 0, 0, 1, 5);
        Outbox outbox = new Outbox(channel, 10, () -> { });
        Thread writer = start(outbox);

        outbox.send("one");
        outbox.send("two");
        outbox.closeAfterFlush();
        writer.join(5000);

        assertEquals("one\ntwo\n", channel.received.toString(StandardCharsets.UTF_8));
    }
}
