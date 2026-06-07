package com.example.messenger.server;

import java.io.IOException;
import java.sql.SQLException;
import java.util.concurrent.CountDownLatch;

public class ServerApp {
    public static final int PORT = 5555;

    public static void main(String[] args) throws IOException, SQLException, InterruptedException {
        MessengerServer server = new MessengerServer(new ServerEventListener() {
            @Override
            public void onLog(String message) {
                System.out.println(message);
            }
        });
        server.start(PORT);
        new CountDownLatch(1).await();
    }
}
