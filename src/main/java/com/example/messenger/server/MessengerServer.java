package com.example.messenger.server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class MessengerServer implements AutoCloseable {
    private final Database database;
    private final Map<String, ClientHandler> onlineUsers = new ConcurrentHashMap<>();
    private final ServerEventListener listener;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running;

    public MessengerServer(ServerEventListener listener) throws SQLException {
        this.database = new Database();
        this.listener = listener;
    }

    public synchronized void start(int port) throws IOException {
        if (running) {
            return;
        }

        serverSocket = new ServerSocket(port);
        running = true;
        acceptThread = new Thread(this::acceptLoop, "messenger-server");
        acceptThread.setDaemon(true);
        acceptThread.start();
        listener.onLog("Server started on port " + port);
    }

    public synchronized void stop() throws IOException {
        running = false;
        if (serverSocket != null && !serverSocket.isClosed()) {
            serverSocket.close();
        }
        onlineUsers.clear();
        listener.onUsersChanged();
        listener.onLog("Server stopped");
    }

    public Database database() {
        return database;
    }

    public boolean isRunning() {
        return running;
    }

    @Override
    public void close() throws IOException {
        stop();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                Thread clientThread = new Thread(new ClientHandler(socket, database, onlineUsers, listener));
                clientThread.setDaemon(true);
                clientThread.start();
                listener.onLog("Client connected: " + socket.getRemoteSocketAddress());
            } catch (IOException ex) {
                if (running) {
                    listener.onLog("Accept failed: " + ex.getMessage());
                }
            }
        }
    }
}
