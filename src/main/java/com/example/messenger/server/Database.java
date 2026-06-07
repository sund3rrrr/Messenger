package com.example.messenger.server;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

public class Database {
    private static final String DB_URL = "jdbc:sqlite:messenger.db";
    private static final String DEFAULT_AVATAR = "🙂";
    private final SecureRandom random = new SecureRandom();

    public Database() throws SQLException {
        initialize();
    }

    public synchronized boolean register(String username, String password) throws SQLException {
        if (!isValidUsername(username) || password == null || password.isBlank()) {
            return false;
        }

        String normalizedUsername = username.trim();
        byte[] salt = new byte[16];
        random.nextBytes(salt);

        String sql = "insert into users(username, password_hash, salt, avatar) values(?, ?, ?, ?)";
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizedUsername);
            statement.setString(2, hashPassword(password, salt));
            statement.setString(3, HexFormat.of().formatHex(salt));
            statement.setString(4, DEFAULT_AVATAR);
            statement.executeUpdate();
            return true;
        } catch (SQLException ex) {
            if (ex.getMessage() != null && ex.getMessage().contains("UNIQUE")) {
                return false;
            }
            throw ex;
        }
    }

    public synchronized Optional<Integer> login(String username, String password) throws SQLException {
        String sql = "select id, password_hash, salt from users where username = ?";
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }

                byte[] salt = HexFormat.of().parseHex(resultSet.getString("salt"));
                String expectedHash = resultSet.getString("password_hash");
                String actualHash = hashPassword(password, salt);
                if (expectedHash.equals(actualHash)) {
                    return Optional.of(resultSet.getInt("id"));
                }
                return Optional.empty();
            }
        }
    }

    public synchronized List<String> users() throws SQLException {
        List<String> users = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement("select username, avatar from users order by username");
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                users.add(resultSet.getString("username") + "|" + resultSet.getString("avatar"));
            }
        }
        return users;
    }

    public synchronized List<String> usersFor(String currentUser) throws SQLException {
        List<String> users = new ArrayList<>();
        String sql = """
                select u.username, u.avatar, coalesce(max(m.id), 0) as last_message_id
                from users u
                left join contacts c on c.owner = ? and c.contact = u.username
                left join messages m on
                    (m.sender = ? and m.recipient = u.username)
                    or (m.recipient = ? and m.sender = u.username)
                where u.username <> ?
                    and (c.contact is not null or m.id is not null)
                group by u.id, u.username, u.avatar
                order by last_message_id desc, u.username
                """;
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, currentUser);
            statement.setString(2, currentUser);
            statement.setString(3, currentUser);
            statement.setString(4, currentUser);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    users.add(resultSet.getString("username") + "|" + resultSet.getString("avatar"));
                }
            }
        }
        return users;
    }

    public synchronized boolean addContact(String owner, String contact) throws SQLException {
        if (owner == null || contact == null || owner.equals(contact) || !userExists(contact)) {
            return false;
        }

        String sql = "insert or ignore into contacts(owner, contact) values(?, ?)";
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, owner);
            statement.setString(2, contact);
            statement.executeUpdate();
            return true;
        }
    }

    private boolean userExists(String username) throws SQLException {
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement("select 1 from users where username = ?")) {
            statement.setString(1, username);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    public synchronized Optional<String> avatar(String username) throws SQLException {
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement("select avatar from users where username = ?")) {
            statement.setString(1, username);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.ofNullable(resultSet.getString("avatar"));
                }
            }
        }
        return Optional.empty();
    }

    public synchronized boolean updateAvatar(String username, String avatar) throws SQLException {
        if (username == null || avatar == null || avatar.isBlank() || avatar.length() > 8) {
            return false;
        }

        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement("update users set avatar = ? where username = ?")) {
            statement.setString(1, avatar.trim());
            statement.setString(2, username);
            return statement.executeUpdate() > 0;
        }
    }

    public synchronized MessageRecord saveMessage(String sender, String recipient, String body) throws SQLException {
        return saveMessage(sender, recipient, body, "TEXT", "", "");
    }

    public synchronized MessageRecord saveMessage(String sender, String recipient, String body,
                                                  String type, String fileName, String fileData) throws SQLException {
        String createdAt = Instant.now().toString();
        String safeType = type == null || type.isBlank() ? "TEXT" : type;
        String sql = """
                insert into messages(sender, recipient, body, created_at, message_type, file_name, file_data)
                values(?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sender);
            statement.setString(2, recipient);
            statement.setString(3, body == null ? "" : body);
            statement.setString(4, createdAt);
            statement.setString(5, safeType);
            statement.setString(6, fileName == null ? "" : fileName);
            statement.setString(7, fileData == null ? "" : fileData);
            statement.executeUpdate();
            long id;
            try (Statement idStatement = connection.createStatement();
                 ResultSet resultSet = idStatement.executeQuery("select last_insert_rowid()")) {
                id = resultSet.next() ? resultSet.getLong(1) : 0L;
            }
            return new MessageRecord(id, sender, recipient, body == null ? "" : body, createdAt, false,
                    safeType, fileName == null ? "" : fileName, fileData == null ? "" : fileData);
        }
    }

    public synchronized List<MessageRecord> history(String firstUser, String secondUser) throws SQLException {
        List<MessageRecord> messages = new ArrayList<>();
        String sql = """
                select id, sender, recipient, body, created_at, read_at, message_type, file_name, file_data
                from messages
                where (sender = ? and recipient = ?) or (sender = ? and recipient = ?)
                order by id
                """;
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, firstUser);
            statement.setString(2, secondUser);
            statement.setString(3, secondUser);
            statement.setString(4, firstUser);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    messages.add(new MessageRecord(
                            resultSet.getLong("id"),
                            resultSet.getString("sender"),
                            resultSet.getString("recipient"),
                            resultSet.getString("body"),
                            resultSet.getString("created_at"),
                            resultSet.getString("read_at") != null,
                            resultSet.getString("message_type"),
                            resultSet.getString("file_name"),
                            resultSet.getString("file_data")
                    ));
                }
            }
        }
        return messages;
    }

    public synchronized Optional<MessageRecord> editMessage(long id, String editor, String newBody) throws SQLException {
        if (newBody == null || newBody.isBlank()) {
            return Optional.empty();
        }
        String updateSql = """
                update messages
                set body = ?
                where id = ? and sender = ? and message_type = 'TEXT'
                """;
        try (Connection connection = connect();
             PreparedStatement update = connection.prepareStatement(updateSql)) {
            update.setString(1, newBody.trim());
            update.setLong(2, id);
            update.setString(3, editor);
            if (update.executeUpdate() == 0) {
                return Optional.empty();
            }
        }
        return messageById(id);
    }

    public synchronized Optional<MessageRecord> deleteMessage(long id, String owner) throws SQLException {
        Optional<MessageRecord> message = messageById(id);
        if (message.isEmpty() || !message.get().sender().equals(owner)) {
            return Optional.empty();
        }
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement("delete from messages where id = ? and sender = ?")) {
            statement.setLong(1, id);
            statement.setString(2, owner);
            if (statement.executeUpdate() == 0) {
                return Optional.empty();
            }
        }
        return message;
    }

    private Optional<MessageRecord> messageById(long id) throws SQLException {
        String sql = """
                select id, sender, recipient, body, created_at, read_at, message_type, file_name, file_data
                from messages
                where id = ?
                """;
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(new MessageRecord(
                        resultSet.getLong("id"),
                        resultSet.getString("sender"),
                        resultSet.getString("recipient"),
                        resultSet.getString("body"),
                        resultSet.getString("created_at"),
                        resultSet.getString("read_at") != null,
                        resultSet.getString("message_type"),
                        resultSet.getString("file_name"),
                        resultSet.getString("file_data")
                ));
            }
        }
    }

    public synchronized int markRead(String sender, String recipient) throws SQLException {
        String sql = """
                update messages
                set read_at = ?
                where sender = ? and recipient = ? and read_at is null
                """;
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, Instant.now().toString());
            statement.setString(2, sender);
            statement.setString(3, recipient);
            return statement.executeUpdate();
        }
    }

    public synchronized List<Conversation> conversations() throws SQLException {
        List<Conversation> conversations = new ArrayList<>();
        String sql = """
                select
                    case when sender < recipient then sender else recipient end as first_user,
                    case when sender < recipient then recipient else sender end as second_user,
                    max(id) as last_message_id
                from messages
                group by 1, 2
                order by last_message_id desc
                """;
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                conversations.add(new Conversation(
                        resultSet.getString("first_user"),
                        resultSet.getString("second_user")
                ));
            }
        }
        return conversations;
    }

    public record Conversation(String firstUser, String secondUser) {
        @Override
        public String toString() {
            return firstUser + " <--> " + secondUser;
        }
    }

    public record MessageRecord(long id, String sender, String recipient, String body, String createdAt, boolean read,
                                String type, String fileName, String fileData) {
    }

    private void initialize() throws SQLException {
        try (Connection connection = connect();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    create table if not exists users (
                        id integer primary key autoincrement,
                        username text not null unique,
                        password_hash text not null,
                        salt text not null,
                        avatar text not null default '🙂'
                    )
                    """);
            addAvatarColumnIfMissing(connection);
            statement.executeUpdate("""
                    create table if not exists messages (
                        id integer primary key autoincrement,
                        sender text not null,
                        recipient text not null,
                        body text not null,
                        created_at text not null,
                        read_at text,
                        message_type text not null default 'TEXT',
                        file_name text not null default '',
                        file_data text not null default ''
                    )
                    """);
            statement.executeUpdate("""
                    create table if not exists contacts (
                        owner text not null,
                        contact text not null,
                        primary key(owner, contact)
                    )
                    """);
            addReadAtColumnIfMissing(connection);
            addMessageColumnIfMissing(connection, "message_type", "text not null default 'TEXT'");
            addMessageColumnIfMissing(connection, "file_name", "text not null default ''");
            addMessageColumnIfMissing(connection, "file_data", "text not null default ''");
        }
    }

    private void addAvatarColumnIfMissing(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("select avatar from users limit 1")) {
            statement.executeQuery();
        } catch (SQLException ex) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("alter table users add column avatar text not null default '🙂'");
            }
        }
    }

    private void addReadAtColumnIfMissing(Connection connection) throws SQLException {
        addMessageColumnIfMissing(connection, "read_at", "text");
    }

    private void addMessageColumnIfMissing(Connection connection, String column, String definition) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("select " + column + " from messages limit 1")) {
            statement.executeQuery();
        } catch (SQLException ex) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("alter table messages add column " + column + " " + definition);
            }
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(DB_URL);
    }

    private boolean isValidUsername(String username) {
        return username != null && username.trim().matches("[A-Za-z0-9_]{3,24}");
    }

    private String hashPassword(String password, byte[] salt) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            byte[] hash = digest.digest(password.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
