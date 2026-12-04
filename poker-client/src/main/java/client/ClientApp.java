package client;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class ClientApp {

    // set by the keyboard thread, read by the main thread
    private static volatile boolean quitting = false;

    public static void main(String[] args) throws IOException {
        try (Socket socket = new Socket("localhost", 5555)) {
            OutputStream outputStream = socket.getOutputStream();
            BufferedReader bufferedReader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

            send(outputStream, "- - HELLO VERSION=1");
            System.out.println(bufferedReader.readLine());

            // Helper thread: reads the keyboard and sends what the user types.
            // It is a daemon: reading System.in cannot be interrupted, so this thread
            // must never keep the program alive.
            Thread keyboardThread = new Thread(() -> readKeyboard(socket, outputStream));
            keyboardThread.setDaemon(true);
            keyboardThread.start();

            // Main thread: listens to the server until the connection ends.
            try {
                String line;
                while ((line = bufferedReader.readLine()) != null) {
                    System.out.println(line);
                }
            } catch (IOException e) {
                if (!quitting) {
                    System.out.println("Connection lost: " + e.getMessage());
                }
            }
            System.out.println(quitting ? "Bye." : "Disconnected from the server.");
        }
    }

    private static void readKeyboard(Socket socket, OutputStream outputStream) {
        BufferedReader keyboard = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8));
        try {
            String typed;
            while ((typed = keyboard.readLine()) != null) {
                if (typed.equals("quit")) {
                    break;
                }
                send(outputStream, typed);
            }
        } catch (IOException e) {
            // the socket is gone: the main thread reports it
        }
        quitting = true;
        try {
            socket.close();
        } catch (IOException e) {
            // nothing more to do
        }
    }

    public static void send(OutputStream out, String line) throws IOException {
        byte[] lineBytes = (line + "\n").getBytes(StandardCharsets.UTF_8);

        out.write(lineBytes);
        out.flush();
    }
}