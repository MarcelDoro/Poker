package protocol;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** P-T5 / P-T11: lines out of pieces of a byte stream, with no sockets. */
class LineFramerTest {

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void aCompleteLineIsReturnedWithoutItsLineEnding() {
        LineFramer framer = new LineFramer();

        assertEquals(List.of("g1 p1 BET"), framer.feed(bytes("g1 p1 BET\n")));
        assertEquals(0, framer.pendingBytes());
    }

    @Test
    void twoLinesInOneChunkAreBothReturnedInOrder() {
        LineFramer framer = new LineFramer();

        assertEquals(List.of("g1 p1 BET", "g1 p2 CALL"), framer.feed(bytes("g1 p1 BET\ng1 p2 CALL\n")));
    }

    @Test
    void aLineSplitInTwoChunksIsJoined() {
        LineFramer framer = new LineFramer();

        assertEquals(List.of(), framer.feed(bytes("g1 p1 BE")));
        assertEquals(8, framer.pendingBytes());
        assertEquals(List.of("g1 p1 BET"), framer.feed(bytes("T\n")));
        assertEquals(0, framer.pendingBytes());
    }

    @Test
    void theEndOfAnUnfinishedLineIsKeptForTheNextChunk() {
        LineFramer framer = new LineFramer();

        assertEquals(List.of("g1 p1 BET"), framer.feed(bytes("g1 p1 BET\ng1 p2 CA")));
        assertEquals(8, framer.pendingBytes());
        assertEquals(List.of("g1 p2 CALL", "g1 p1 FOLD"), framer.feed(bytes("LL\ng1 p1 FOLD\n")));
    }

    @Test
    void aLineDeliveredOneByteAtATimeIsRebuilt() {
        LineFramer framer = new LineFramer();
        List<String> lines = new ArrayList<>();

        for (byte b : bytes("g1 p1 DRAW CARDS=0,2\ng1 p2 STATUS\n")) {
            lines.addAll(framer.feed(new byte[] {b}));
        }

        assertEquals(List.of("g1 p1 DRAW CARDS=0,2", "g1 p2 STATUS"), lines);
    }

    @Test
    void aMultiByteCharacterSplitBetweenReadsIsDecodedCorrectly() {
        byte[] all = bytes("- - CREATE NAME=Zażółć\n");
        // Cut the stream in the middle of the two-byte character "ż" (bytes 0xC5 0xBC).
        int cut = indexOf(all, (byte) 0xC5) + 1;

        for (int split = 1; split < all.length; split++) {
            LineFramer framer = new LineFramer();
            List<String> lines = new ArrayList<>(framer.feed(all, 0, split));
            lines.addAll(framer.feed(all, split, all.length - split));
            assertEquals(List.of("- - CREATE NAME=Zażółć"), lines, "split at " + split);
        }
        LineFramer framer = new LineFramer();
        assertEquals(List.of(), framer.feed(all, 0, cut));
        assertEquals(List.of("- - CREATE NAME=Zażółć"), framer.feed(all, cut, all.length - cut));
    }

    private static int indexOf(byte[] data, byte value) {
        for (int i = 0; i < data.length; i++) {
            if (data[i] == value) {
                return i;
            }
        }
        throw new AssertionError("byte not found");
    }

    @Test
    void onlyTheGivenRangeOfTheArrayIsUsed() {
        LineFramer framer = new LineFramer();
        byte[] data = bytes("XXg1 p1 BET\nYY");

        assertEquals(List.of("g1 p1 BET"), framer.feed(data, 2, 10));
        assertEquals(0, framer.pendingBytes());
    }

    @Test
    void anEmptyLineIsReturnedAsAnEmptyString() {
        LineFramer framer = new LineFramer();

        assertEquals(List.of("", "g1 p1 BET"), framer.feed(bytes("\ng1 p1 BET\n")));
    }

    @Test
    void aCarriageReturnBeforeTheLineEndingIsDropped() {
        LineFramer framer = new LineFramer();

        assertEquals(List.of("g1 p1 BET", "g1 p2 FOLD"), framer.feed(bytes("g1 p1 BET\r\ng1 p2 FOLD\r\n")));
    }

    @Test
    void aByteBufferIsConsumedAndFramedTheSameWay() {
        LineFramer framer = new LineFramer();
        ByteBuffer buffer = ByteBuffer.wrap(bytes("g1 p1 BET\ng1 p2 CA"));

        assertEquals(List.of("g1 p1 BET"), framer.feed(buffer));
        assertEquals(0, buffer.remaining());
        assertEquals(List.of("g1 p2 CALL"), framer.feed(ByteBuffer.wrap(bytes("LL\n"))));
    }

    @Test
    void framedLinesCanBeParsedAsRequests() {
        LineFramer framer = new LineFramer();

        List<String> lines = framer.feed(bytes("- - HELLO VERSION=1\n- - CREATE NAME=Ala PLAYERS=3\n"));

        assertEquals(ClientAction.HELLO, Request.parse(lines.get(0)).action());
        assertEquals(3, Request.parse(lines.get(1)).players(2));
    }

    // ------------------------------------------------------------ Limits

    @Test
    void aLineOfExactlyTheLimitIsAccepted() {
        LineFramer framer = new LineFramer();
        String line = "a".repeat(Message.MAX_LINE_BYTES);

        assertEquals(List.of(line), framer.feed(bytes(line + "\n")));
        assertEquals(List.of(line), framer.feed(bytes(line + "\r\n")));
    }

    @Test
    void aLineOneByteOverTheLimitIsRejected() {
        LineFramer framer = new LineFramer();
        byte[] data = bytes("a".repeat(Message.MAX_LINE_BYTES + 1) + "\n");

        assertEquals(ErrorCode.LINE_TOO_LONG, assertThrows(ProtocolException.class, () -> framer.feed(data)).code());
    }

    @Test
    void aStreamWithoutLineEndingIsStoppedInsteadOfGrowingForever() {
        LineFramer framer = new LineFramer();
        byte[] data = new byte[100_000];
        java.util.Arrays.fill(data, (byte) 'a');

        assertEquals(ErrorCode.LINE_TOO_LONG, assertThrows(ProtocolException.class, () -> framer.feed(data)).code());
    }

    @Test
    void aByteLimitCountsBytesNotCharacters() {
        LineFramer framer = new LineFramer();

        assertEquals(List.of("ż".repeat(100)), framer.feed(bytes("ż".repeat(100) + "\n")));        // 200 bytes
        assertEquals(ErrorCode.LINE_TOO_LONG,
                assertThrows(ProtocolException.class, () -> new LineFramer().feed(bytes("ż".repeat(101) + "\n"))).code());
    }

    @Test
    void invalidUtf8IsBadSyntax() {
        LineFramer framer = new LineFramer();
        byte[] data = {'g', '1', ' ', (byte) 0xC3, (byte) 0x28, '\n'};

        assertEquals(ErrorCode.BAD_SYNTAX, assertThrows(ProtocolException.class, () -> framer.feed(data)).code());
    }

    @Test
    void afterAnErrorTheFramerRefusesMoreInput() {
        LineFramer framer = new LineFramer();
        assertThrows(ProtocolException.class, () -> framer.feed(new byte[] {(byte) 0xFF, '\n'}));

        assertThrows(IllegalStateException.class, () -> framer.feed(bytes("g1 p1 BET\n")));
    }
}
