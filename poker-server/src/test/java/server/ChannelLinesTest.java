package server;

import org.junit.jupiter.api.Test;
import protocol.LineFramer;
import protocol.ProtocolException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Deterministic tests of the read side: the "network" is a script of byte chunks, so the test decides exactly where
 * the reads end, which a real TCP test cannot.
 */
class ChannelLinesTest {

    /** A channel that returns the given chunks, never more than the buffer can take, then the end of the stream. */
    private static final class ScriptedChannel implements ReadableByteChannel {
        private final List<byte[]> chunks = new ArrayList<>();
        private int reads;

        ScriptedChannel(byte[]... chunks) {
            this.chunks.addAll(List.of(chunks));
        }

        static byte[] bytes(String text) {
            return text.getBytes(StandardCharsets.UTF_8);
        }

        int reads() {
            return reads;
        }

        @Override
        public int read(ByteBuffer target) {
            reads++;
            if (chunks.isEmpty()) {
                return -1;
            }
            byte[] chunk = chunks.get(0);
            int count = Math.min(chunk.length, target.remaining());
            target.put(chunk, 0, count);
            if (count == chunk.length) {
                chunks.remove(0);
            } else {
                chunks.set(0, java.util.Arrays.copyOfRange(chunk, count, chunk.length));
            }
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

    private static List<String> linesFrom(ScriptedChannel channel) throws IOException {
        List<String> lines = new ArrayList<>();
        ChannelLines.read(channel, new LineFramer(), lines::add);
        return lines;
    }

    @Test
    void aLineSplitAcrossReadsIsDeliveredOnceAndWhole() throws Exception {
        ScriptedChannel channel = new ScriptedChannel(
                ScriptedChannel.bytes("g1 p1 "), ScriptedChannel.bytes("BE"), ScriptedChannel.bytes("T\n"));
        assertEquals(List.of("g1 p1 BET"), linesFrom(channel));
    }

    @Test
    void severalLinesInOneReadAreDeliveredInOrder() throws Exception {
        ScriptedChannel channel = new ScriptedChannel(ScriptedChannel.bytes("g1 p1 CHECK\ng1 p2 BET\ng1 p"));
        assertEquals(List.of("g1 p1 CHECK", "g1 p2 BET"), linesFrom(channel));   // the unfinished end is not a line
    }

    @Test
    void aLineEndingAtTheEndOfTheStreamWithoutLfIsNotDelivered() throws Exception {
        assertEquals(List.of("a"), linesFrom(new ScriptedChannel(ScriptedChannel.bytes("a\nb"))));
    }

    @Test
    void aCharacterSplitInsideItsUtf8BytesIsDecodedCorrectly() throws Exception {
        byte[] all = ScriptedChannel.bytes("- - CREATE NAME=Zażółć\n");
        int cut = ScriptedChannel.bytes("- - CREATE NAME=Za").length + 1;          // inside the two bytes of 'ż'
        byte[] first = java.util.Arrays.copyOfRange(all, 0, cut);
        byte[] second = java.util.Arrays.copyOfRange(all, cut, all.length);
        assertEquals(List.of("- - CREATE NAME=Zażółć"),
                linesFrom(new ScriptedChannel(first, second)));
    }

    @Test
    void everyByteArrivingAloneGivesTheSameLines() throws Exception {
        byte[] all = ScriptedChannel.bytes("g1 p1 CHECK\ng1 - JOIN NAME=Zażółć\n");
        byte[][] single = new byte[all.length][];
        for (int i = 0; i < all.length; i++) {
            single[i] = new byte[] {all[i]};
        }
        assertEquals(List.of("g1 p1 CHECK", "g1 - JOIN NAME=Zażółć"), linesFrom(new ScriptedChannel(single)));
    }

    @Test
    void moreDataThanTheBufferHoldsIsReadInSeveralRounds() throws Exception {
        String one = "g1 p1 STATUS\n";
        String big = one.repeat(300);                                   // 3900 bytes, the buffer holds 1024
        ScriptedChannel channel = new ScriptedChannel(ScriptedChannel.bytes(big));
        List<String> lines = linesFrom(channel);
        assertEquals(300, lines.size());
        assertEquals("g1 p1 STATUS", lines.get(299));
        assertEquals(true, channel.reads() > 3);
    }

    @Test
    void aTooLongLineStopsTheReadingWithAProtocolError() {
        ScriptedChannel channel = new ScriptedChannel(ScriptedChannel.bytes("x".repeat(500)));
        assertThrows(ProtocolException.class, () -> linesFrom(channel));
    }

    @Test
    void anEmptyStreamGivesNoLines() throws Exception {
        assertEquals(List.of(), linesFrom(new ScriptedChannel()));
    }
}
