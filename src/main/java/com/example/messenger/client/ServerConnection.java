package com.example.messenger.client;

import com.example.messenger.common.Protocol;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

public class ServerConnection implements AutoCloseable {
    private final Socket socket;
    private final PrintWriter writer;
    private volatile boolean closedByClient;

    public ServerConnection(String host, int port, Consumer<String[]> onMessage) throws IOException {
        socket = new Socket(host, port);
        writer = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);

        Thread readerThread = new Thread(() -> readLoop(onMessage), "server-reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    public void send(String command, String... parts) {
        writer.println(Protocol.command(command, parts));
    }

    @Override
    public void close() throws IOException {
        closedByClient = true;
        socket.close();
    }

    private void readLoop(Consumer<String[]> onMessage) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                onMessage.accept(Protocol.split(line));
            }
        } catch (IOException ex) {
            if (closedByClient) {
                return;
            }
            onMessage.accept(new String[]{"ERROR", "Connection closed"});
        }
    }
}
