package com.example.messenger.server;

import com.example.messenger.common.Protocol;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class ClientHandler implements Runnable {
    private final Socket socket;
    private final Database database;
    private final Map<String, ClientHandler> onlineUsers;
    private final ServerEventListener listener;
    private static final String FIELD_SEPARATOR = "\u001F";
    private PrintWriter writer;
    private String username;

    public ClientHandler(Socket socket, Database database, Map<String, ClientHandler> onlineUsers, ServerEventListener listener) {
        this.socket = socket;
        this.database = database;
        this.onlineUsers = onlineUsers;
        this.listener = listener;
    }

    @Override
    public void run() {
        try (socket;
             BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
            writer = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);

            String line;
            while ((line = reader.readLine()) != null) {
                handle(Protocol.split(line));
            }
        } catch (IOException | SQLException | IllegalStateException ex) {
            send("ERROR", "Server error: " + ex.getMessage());
        } finally {
            if (username != null) {
                onlineUsers.remove(username);
                broadcastUsers();
                listener.onUsersChanged();
            }
        }
    }

    private void handle(String[] parts) throws SQLException {
        switch (parts[0]) {
            case "REGISTER" -> register(parts);
            case "LOGIN" -> login(parts);
            case "USERS" -> users();
            case "ALL_USERS" -> allUsers();
            case "ADD_CONTACT" -> addContact(parts);
            case "HISTORY" -> history(parts);
            case "MESSAGE" -> message(parts);
            case "ATTACHMENT" -> attachment(parts);
            case "EDIT_MESSAGE" -> editMessage(parts);
            case "DELETE_MESSAGE" -> deleteMessage(parts);
            case "SET_AVATAR" -> setAvatar(parts);
            case "MARK_READ" -> markRead(parts);
            default -> send("ERROR", "Unknown command");
        }
    }

    private void register(String[] parts) throws SQLException {
        if (parts.length < 3) {
            send("REGISTER_FAIL", "Username and password are required");
            return;
        }
        boolean registered = database.register(parts[1], parts[2]);
        send(registered ? "REGISTER_OK" : "REGISTER_FAIL",
                registered ? "User registered" : "Use 3-24 letters, digits or underscore; username must be free");
        if (registered) {
            broadcastAllUsers();
        }
    }

    private void login(String[] parts) throws SQLException {
        if (parts.length < 3) {
            send("LOGIN_FAIL", "Username and password are required");
            return;
        }

        Optional<Integer> userId = database.login(parts[1], parts[2]);
        if (userId.isPresent()) {
            username = parts[1];
            onlineUsers.put(username, this);
            send("LOGIN_OK", username, database.avatar(username).orElse("🙂"));
            sendAllUsers();
            broadcastUsers();
            listener.onUsersChanged();
            listener.onLog(username + " logged in");
        } else {
            send("LOGIN_FAIL", "Wrong username or password");
        }
    }

    private void setAvatar(String[] parts) throws SQLException {
        requireLogin();
        if (parts.length < 2) {
            send("ERROR", "Avatar is required");
            return;
        }

        if (database.updateAvatar(username, parts[1])) {
            send("AVATAR_OK", parts[1]);
            broadcastUsers();
            broadcastAllUsers();
            listener.onUsersChanged();
        } else {
            send("ERROR", "Cannot update avatar");
        }
    }

    private void users() throws SQLException {
        requireLogin();
        sendUsers();
    }

    private void allUsers() throws SQLException {
        requireLogin();
        sendAllUsers();
    }

    private void addContact(String[] parts) throws SQLException {
        requireLogin();
        if (parts.length < 2 || parts[1].isBlank()) {
            send("ERROR", "Contact is required");
            return;
        }

        if (database.addContact(username, parts[1])) {
            send("CONTACT_OK", parts[1]);
            sendUsers();
        } else {
            send("ERROR", "Cannot add contact");
        }
    }

    private void history(String[] parts) throws SQLException {
        requireLogin();
        if (parts.length < 2) {
            send("ERROR", "Recipient is required");
            return;
        }

        String chatUser = parts[1];
        markReadFrom(chatUser);

        List<Database.MessageRecord> messages = database.history(username, chatUser);
        send("HISTORY", chatUser, formatMessages(messages));
    }

    private void markRead(String[] parts) throws SQLException {
        requireLogin();
        if (parts.length < 2) {
            return;
        }
        markReadFrom(parts[1]);
    }

    private void markReadFrom(String chatUser) throws SQLException {
        int markedRead = database.markRead(chatUser, username);
        if (markedRead > 0) {
            ClientHandler senderHandler = onlineUsers.get(chatUser);
            if (senderHandler != null) {
                senderHandler.send("READ", username);
            }
        }
    }

    private void message(String[] parts) throws SQLException {
        requireLogin();
        if (parts.length < 3 || parts[2].isBlank()) {
            send("ERROR", "Message text is required");
            return;
        }

        String recipient = parts[1];
        String body = parts[2];
        Database.MessageRecord savedMessage = database.saveMessage(username, recipient, body);
        listener.onMessageSaved(username, recipient, body);
        sendMessageRecord("MESSAGE_SENT", recipient, savedMessage);

        ClientHandler recipientHandler = onlineUsers.get(recipient);
        if (recipientHandler != null) {
            recipientHandler.sendMessageRecord("MESSAGE", username, savedMessage);
        }
    }

    private void attachment(String[] parts) throws SQLException {
        requireLogin();
        if (parts.length < 5 || parts[3].isBlank()) {
            send("ERROR", "Attachment data is required");
            return;
        }

        String recipient = parts[1];
        String type = parts[2];
        String fileName = parts[3];
        String fileData = parts[4];
        String caption = parts.length > 5 ? parts[5] : "";

        Database.MessageRecord savedMessage = database.saveMessage(username, recipient, caption, type, fileName, fileData);
        listener.onMessageSaved(username, recipient, caption.isBlank() ? "[" + type + "] " + fileName : caption);
        sendMessageRecord("MESSAGE_SENT", recipient, savedMessage);

        ClientHandler recipientHandler = onlineUsers.get(recipient);
        if (recipientHandler != null) {
            recipientHandler.sendMessageRecord("MESSAGE", username, savedMessage);
        }
    }

    private void editMessage(String[] parts) throws SQLException {
        requireLogin();
        if (parts.length < 3 || parts[2].isBlank()) {
            send("ERROR", "Message text is required");
            return;
        }

        long id = parseMessageId(parts[1]);
        Optional<Database.MessageRecord> edited = database.editMessage(id, username, parts[2]);
        if (edited.isEmpty()) {
            send("ERROR", "Cannot edit message");
            return;
        }

        Database.MessageRecord message = edited.get();
        send("MESSAGE_EDITED", String.valueOf(message.id()), message.body());
        ClientHandler recipientHandler = onlineUsers.get(message.recipient());
        if (recipientHandler != null) {
            recipientHandler.send("MESSAGE_EDITED", String.valueOf(message.id()), message.body());
        }
    }

    private void deleteMessage(String[] parts) throws SQLException {
        requireLogin();
        if (parts.length < 2) {
            send("ERROR", "Message id is required");
            return;
        }

        long id = parseMessageId(parts[1]);
        Optional<Database.MessageRecord> deleted = database.deleteMessage(id, username);
        if (deleted.isEmpty()) {
            send("ERROR", "Cannot delete message");
            return;
        }

        Database.MessageRecord message = deleted.get();
        send("MESSAGE_DELETED", String.valueOf(message.id()));
        sendUsers();
        ClientHandler recipientHandler = onlineUsers.get(message.recipient());
        if (recipientHandler != null) {
            recipientHandler.send("MESSAGE_DELETED", String.valueOf(message.id()));
            recipientHandler.sendUsers();
        }
    }

    private long parseMessageId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }

    private void requireLogin() {
        if (username == null) {
            throw new IllegalStateException("Login first");
        }
    }

    private void send(String name, String... parts) {
        if (writer != null) {
            writer.println(Protocol.command(name, parts));
        }
    }

    private void sendMessageRecord(String command, String chatUser, Database.MessageRecord message) {
        send(command,
                chatUser,
                String.valueOf(message.id()),
                message.body(),
                message.createdAt(),
                String.valueOf(message.read()),
                message.type(),
                message.fileName(),
                message.fileData());
    }

    private void broadcastUsers() {
        onlineUsers.values().forEach(ClientHandler::sendUsers);
    }

    private void broadcastAllUsers() {
        onlineUsers.values().forEach(ClientHandler::sendAllUsers);
    }

    private void sendUsers() {
        try {
            if (username != null) {
                send("USERS", String.join(",", database.usersFor(username)));
            }
        } catch (SQLException ex) {
            send("ERROR", "Cannot update users: " + ex.getMessage());
        }
    }

    private void sendAllUsers() {
        try {
            if (username != null) {
                send("ALL_USERS", String.join(",", database.users()));
            }
        } catch (SQLException ex) {
            send("ERROR", "Cannot update user search: " + ex.getMessage());
        }
    }

    private String formatMessages(List<Database.MessageRecord> messages) {
        return messages.stream()
                .map(message -> String.join(FIELD_SEPARATOR,
                        String.valueOf(message.id()),
                        message.sender(),
                        message.createdAt(),
                        String.valueOf(message.read()),
                        message.type(),
                        message.fileName(),
                        message.fileData(),
                        message.body()))
                .reduce((first, second) -> first + "\n" + second)
                .orElse("");
    }
}
