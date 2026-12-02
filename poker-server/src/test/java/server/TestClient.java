package server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A scripted client for the tests: plain text over a real socket. Every wait has a time limit. */
final class TestClient implements AutoCloseable {

    private static final int WAIT_MS = 5000;

    private final Socket socket;
    private final BufferedReader in;
    private final OutputStream out;

    TestClient(Server server) throws IOException {
        socket = new Socket(InetAddress.getLoopbackAddress(), server.port());
        socket.setSoTimeout(WAIT_MS);
        socket.setTcpNoDelay(true);
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        out = socket.getOutputStream();
    }

    /** Connects and completes the handshake. */
    static TestClient greeted(Server server) throws IOException {
        TestClient client = new TestClient(server);
        client.send("- - HELLO VERSION=1");
        client.expect("- - OK ACTION=HELLO");
        return client;
    }

    void send(String line) throws IOException {
        sendRaw((line + "\n").getBytes(StandardCharsets.UTF_8));
    }

    void sendRaw(byte[] bytes) throws IOException {
        out.write(bytes);
        out.flush();
    }

    /** Reads the next line; fails if none arrives in time or the server closed the connection. */
    String read() throws IOException {
        socket.setSoTimeout(WAIT_MS);
        try {
            String line = in.readLine();
            if (line == null) {
                throw new AssertionError("the server closed the connection");
            }
            return line;
        } catch (SocketTimeoutException e) {
            throw new AssertionError("no line within " + WAIT_MS + " ms");
        }
    }

    /** Reads lines and compares them one by one with the expected text. */
    void expect(String... lines) throws IOException {
        for (String line : lines) {
            assertEquals(line, read());
        }
    }

    /** Reads lines up to and including the first one that contains the marker; returns all of them. */
    List<String> readUntil(String marker) throws IOException {
        List<String> lines = new ArrayList<>();
        while (true) {
            String line = read();
            lines.add(line);
            if (line.contains(marker)) {
                return lines;
            }
            if (lines.size() > 200) {
                throw new AssertionError("marker not found: " + marker + " in " + lines);
            }
        }
    }

    /** Asserts that nothing arrives for a short time. */
    void expectSilence() throws IOException {
        socket.setSoTimeout(300);
        try {
            String line = in.readLine();
            throw new AssertionError("expected silence but got: " + line);
        } catch (SocketTimeoutException e) {
            // good: nothing was sent
        }
    }

    /** Asserts that the server closed the connection. */
    void expectClosed() throws IOException {
        socket.setSoTimeout(WAIT_MS);
        try {
            String line = in.readLine();
            assertEquals(null, line);
        } catch (SocketTimeoutException e) {
            throw new AssertionError("the connection was not closed");
        } catch (IOException e) {
            assertTrue(true); // a reset also means closed
        }
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException e) {
            // ignore
        }
    }
}
