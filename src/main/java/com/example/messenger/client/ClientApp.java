package com.example.messenger.client;

import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.TranslateTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import javafx.stage.FileChooser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Base64;
import java.util.Set;

public class ClientApp extends Application {
    private static final String FIELD_SEPARATOR = "\u001F";
    private static final ZoneId LOCAL_ZONE = ZoneId.systemDefault();
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final int MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024;
    private ServerConnection connection;
    private final ObservableList<String> users = FXCollections.observableArrayList();
    private final FilteredList<String> filteredUsers = new FilteredList<>(users);
    private final ObservableList<String> allKnownUsers = FXCollections.observableArrayList();
    private final ListView<String> userList = new ListView<>(filteredUsers);
    private final VBox messagesBox = new VBox(8);
    private final ScrollPane messagesScroll = new ScrollPane(messagesBox);
    private final Label chatTitle = new Label("Choose a chat");
    private final Label chatSubtitle = new Label("Messages will appear here");
    private final Label headerAvatar = new Label(" ");
    private final TextField messageField = new TextField();
    private final TextField searchField = new TextField();
    private Button voiceButton;
    private Button themeButton;
    private TargetDataLine recordingLine;
    private ByteArrayOutputStream recordingBuffer;
    private Thread recordingThread;
    private boolean recording;
    private boolean darkTheme;
    private Button currentAvatarButton;
    private final Map<String, ObservableList<ChatMessage>> conversations = new HashMap<>();
    private final Map<String, Integer> unreadCounts = new HashMap<>();
    private final Map<String, String> userAvatars = new HashMap<>();
    private final Set<String> loadedConversations = new HashSet<>();
    private final String[] avatarOptions = {
            "😀", "😁", "😂", "😃", "😄", "😅", "😆", "😉",
            "😊", "😋", "😎", "😍", "😘", "😗", "😙", "😚",
            "😜", "😝", "😛", "😐", "😑", "😶", "😏", "😒",
            "😌", "😔", "😪", "😴", "😷", "😲", "😭", "😱"
    };
    private Stage primaryStage;
    private String currentUser;
    private String currentAvatar = "🙂";
    private String selectedUser;
    private String connectedHost;
    private int connectedPort;

    @Override
    public void start(Stage stage) {
        primaryStage = stage;
        stage.setTitle("Messenger");
        stage.getIcons().add(new Image(getClass().getResourceAsStream("/images/app-icon.png")));
        stage.setMinWidth(760);
        stage.setMinHeight(520);
        setSceneAnimated(createScene(loginView(), 520, 430), true);
        stage.show();
    }

    @Override
    public void stop() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    private StackPane loginView() {
        TextField hostField = new TextField("localhost");
        TextField portField = new TextField("5555");
        TextField usernameField = new TextField();
        PasswordField passwordField = new PasswordField();
        Button loginButton = new Button("Log in");
        Button registerButton = new Button("Create account");

        hostField.setPromptText("Server IP address");
        portField.setPromptText("Port");
        usernameField.setPromptText("Username");
        passwordField.setPromptText("Password");
        loginButton.getStyleClass().add("primary-button");
        registerButton.getStyleClass().add("secondary-button");
        loginButton.setMaxWidth(Double.MAX_VALUE);
        registerButton.setMaxWidth(Double.MAX_VALUE);

        loginButton.setOnAction(event -> authenticate(hostField, portField, usernameField, passwordField, "LOGIN"));
        registerButton.setOnAction(event -> authenticate(hostField, portField, usernameField, passwordField, "REGISTER"));

        Label title = new Label("Messenger");
        title.getStyleClass().add("login-title");
        Label subtitle = new Label("Connect to the server and sign in");
        subtitle.getStyleClass().add("login-subtitle");

        GridPane grid = new GridPane();
        grid.getStyleClass().add("login-card");
        grid.setPadding(new Insets(34));
        grid.setVgap(12);
        grid.setHgap(12);
        grid.setAlignment(Pos.CENTER);
        grid.add(title, 0, 0, 2, 1);
        grid.add(subtitle, 0, 1, 2, 1);
        grid.add(new Label("Server IP"), 0, 2);
        grid.add(hostField, 1, 2);
        grid.add(new Label("Port"), 0, 3);
        grid.add(portField, 1, 3);
        grid.add(new Label("Username"), 0, 4);
        grid.add(usernameField, 1, 4);
        grid.add(new Label("Password"), 0, 5);
        grid.add(passwordField, 1, 5);
        grid.add(loginButton, 1, 6);
        grid.add(registerButton, 1, 7);

        StackPane root = new StackPane(grid);
        root.getStyleClass().add("login-root");

        hostField.setOnAction(event -> portField.requestFocus());
        portField.setOnAction(event -> usernameField.requestFocus());
        usernameField.setOnAction(event -> passwordField.requestFocus());
        passwordField.setOnAction(event -> loginButton.fire());
        return root;
    }

    private BorderPane chatView() {
        configureChatList();
        configureMessages();

        Button sendButton = new Button("➤");
        sendButton.getStyleClass().add("send-button");
        sendButton.setTooltip(new Tooltip("Send"));
        sendButton.setOnAction(event -> sendMessage());
        sendButton.disableProperty().bind(messageField.textProperty().isEmpty().or(userList.getSelectionModel().selectedItemProperty().isNull()));

        Button photoButton = new Button("Photo");
        photoButton.getStyleClass().add("attachment-button");
        photoButton.setOnAction(event -> chooseAndSendImage());

        Button fileButton = new Button("File");
        fileButton.getStyleClass().add("attachment-button");
        fileButton.setOnAction(event -> chooseAndSendFile());

        voiceButton = new Button("🎙");
        voiceButton.getStyleClass().add("attachment-button");
        voiceButton.getStyleClass().add("voice-button");
        voiceButton.setTooltip(new Tooltip("Voice message"));
        voiceButton.setOnAction(event -> toggleRecording());

        messageField.setPromptText("Write a message...");
        messageField.setOnAction(event -> sendMessage());
        messageField.getStyleClass().add("message-input");

        HBox input = new HBox(8, photoButton, fileButton, messageField, sendButton, voiceButton);
        input.getStyleClass().add("composer");
        input.setPadding(new Insets(12, 16, 16, 16));
        HBox.setHgrow(messageField, Priority.ALWAYS);

        VBox conversation = new VBox(header(), messagesScroll, input);
        VBox.setVgrow(messagesScroll, Priority.ALWAYS);
        conversation.getStyleClass().add("conversation");

        BorderPane root = new BorderPane();
        root.getStyleClass().add("app-root");
        root.setLeft(sidebar());
        root.setCenter(conversation);
        return root;
    }

    private VBox sidebar() {
        Label title = new Label("Chats");
        title.getStyleClass().add("sidebar-title");
        Button addChatButton = new Button("+");
        addChatButton.getStyleClass().add("add-chat-button");
        addChatButton.setTooltip(new Tooltip("Add chat"));
        addChatButton.setOnAction(event -> {
            connection.send("ALL_USERS");
            showAddContactDialog();
        });

        Region titleSpacer = new Region();
        HBox.setHgrow(titleSpacer, Priority.ALWAYS);
        HBox titleRow = new HBox(8, title, titleSpacer, addChatButton);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        searchField.setPromptText("Search");
        searchField.getStyleClass().add("search-field");
        searchField.textProperty().addListener((observable, oldValue, value) -> applyUserFilter(value));

        currentAvatarButton = new Button(currentAvatar);
        currentAvatarButton.getStyleClass().add("avatar-button");
        currentAvatarButton.setOnAction(event -> chooseAvatar());

        Label account = new Label(currentUser + "\n" + connectedHost + ":" + connectedPort);
        account.getStyleClass().add("account-name");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button logoutButton = new Button("⇥");
        logoutButton.getStyleClass().add("logout-button");
        logoutButton.setTooltip(new Tooltip("Log out"));
        logoutButton.setOnAction(event -> logout());

        themeButton = new Button(darkTheme ? "☀" : "☾");
        themeButton.getStyleClass().add("theme-button");
        themeButton.setTooltip(new Tooltip(darkTheme ? "Light theme" : "Dark theme"));
        themeButton.setOnAction(event -> toggleTheme());

        HBox profile = new HBox(10, currentAvatarButton, account, spacer, themeButton, logoutButton);
        profile.setAlignment(Pos.CENTER_LEFT);
        profile.getStyleClass().add("profile-row");

        VBox left = new VBox(14, profile, titleRow, searchField, userList);
        left.getStyleClass().add("sidebar");
        VBox.setVgrow(userList, Priority.ALWAYS);
        return left;
    }

    private void toggleTheme() {
        darkTheme = !darkTheme;
        applyTheme(primaryStage.getScene());
        animateNode(primaryStage.getScene().getRoot(), 0, 0, 0.995, 150);
        if (themeButton != null) {
            themeButton.setText(darkTheme ? "☀" : "☾");
            themeButton.setTooltip(new Tooltip(darkTheme ? "Light theme" : "Dark theme"));
        }
    }

    private void logout() {
        if (recording) {
            cancelRecording();
        }

        try {
            if (connection != null) {
                connection.close();
            }
        } catch (IOException ex) {
            showError("Could not close connection: " + ex.getMessage());
        }

        connection = null;
        users.clear();
        allKnownUsers.clear();
        conversations.clear();
        unreadCounts.clear();
        loadedConversations.clear();
        selectedUser = null;
        currentUser = null;
        connectedHost = null;
        connectedPort = 0;
        chatTitle.setText("Choose a chat");
        chatSubtitle.setText("Messages will appear here");
        messageField.clear();
        searchField.clear();
        setSceneAnimated(createScene(loginView(), 520, 430), false);
    }

    private void cancelRecording() {
        recording = false;
        if (recordingLine != null) {
            recordingLine.stop();
            recordingLine.close();
        }
        if (voiceButton != null) {
            voiceButton.setText("🎙");
            voiceButton.getStyleClass().remove("recording-button");
        }
        recordingLine = null;
        recordingBuffer = null;
    }

    private HBox header() {
        headerAvatar.getStyleClass().add("header-avatar");
        chatTitle.getStyleClass().add("chat-title");
        chatSubtitle.getStyleClass().add("chat-subtitle");

        VBox titleBlock = new VBox(3, chatTitle, chatSubtitle);
        HBox header = new HBox(12, headerAvatar, titleBlock);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("chat-header");
        return header;
    }

    private void configureChatList() {
        userList.getStyleClass().add("chat-list");
        userList.setPrefWidth(250);
        userList.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(String user, boolean empty) {
                super.updateItem(user, empty);
                if (empty || user == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }

                Label avatar = new Label(avatarFor(user));
                avatar.getStyleClass().add("avatar");
                Label name = new Label(user);
                name.getStyleClass().add("chat-name");
                Label preview = new Label(lastPreview(user));
                preview.getStyleClass().add("chat-preview");
                VBox text = new VBox(2, name, preview);

                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);

                HBox row = new HBox(10, avatar, text, spacer);
                int unread = unreadCounts.getOrDefault(user, 0);
                if (unread > 0) {
                    Label badge = new Label(String.valueOf(unread));
                    badge.getStyleClass().add("unread-badge");
                    row.getChildren().add(badge);
                }

                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("chat-row");
                setGraphic(row);
            }
        });

        userList.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> {
            if (newValue != null) {
                selectedUser = newValue;
                unreadCounts.remove(newValue);
                headerAvatar.setText(avatarFor(newValue));
                chatTitle.setText(newValue);
                chatSubtitle.setText("Private chat");
                renderConversation(newValue, true);
                if (!loadedConversations.contains(newValue)) {
                    connection.send("HISTORY", newValue);
                }
                connection.send("MARK_READ", newValue);
                messageField.requestFocus();
                userList.refresh();
            }
        });
    }

    private void configureMessages() {
        messagesBox.getStyleClass().add("messages-box");
        messagesBox.setPadding(new Insets(18));
        messagesScroll.getStyleClass().add("messages-scroll");
        messagesScroll.setFitToWidth(true);
        messagesScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        renderEmptyState();
    }

    private void authenticate(TextField hostField, TextField portField, TextField usernameField,
                              PasswordField passwordField, String command) {
        if (!connectIfNeeded(hostField.getText(), portField.getText())) {
            return;
        }
        connection.send(command, usernameField.getText(), passwordField.getText());
    }

    private boolean connectIfNeeded(String host, String portText) {
        String normalizedHost = host == null || host.isBlank() ? "localhost" : host.trim();
        int port;
        try {
            port = Integer.parseInt(portText.trim());
        } catch (NumberFormatException ex) {
            showError("Port must be a number");
            return false;
        }

        if (connection != null && normalizedHost.equals(connectedHost) && port == connectedPort) {
            return true;
        }

        try {
            if (connection != null) {
                connection.close();
            }
            connection = new ServerConnection(normalizedHost, port, message -> Platform.runLater(() -> handleServerMessage(message)));
            connectedHost = normalizedHost;
            connectedPort = port;
            return true;
        } catch (IOException ex) {
            showError("Could not connect to server " + normalizedHost + ":" + port);
            return false;
        }
    }

    private void chooseAvatar() {
        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("Choose avatar");
        dialog.setHeaderText(null);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);
        dialog.getDialogPane().getStyleClass().add("avatar-dialog");
        dialog.getDialogPane().getStylesheets().add(getClass().getResource("/styles/app.css").toExternalForm());
        if (darkTheme) {
            dialog.getDialogPane().getStyleClass().add("dark-theme");
        }

        Label preview = new Label(currentAvatar);
        preview.getStyleClass().add("avatar-preview");
        Label title = new Label("Choose a mood");
        title.getStyleClass().add("avatar-dialog-title");
        Label subtitle = new Label("This emoji will appear next to your name");
        subtitle.getStyleClass().add("avatar-dialog-subtitle");

        VBox header = new VBox(4, preview, title, subtitle);
        header.setAlignment(Pos.CENTER);

        GridPane grid = new GridPane();
        grid.getStyleClass().add("emoji-grid");
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setAlignment(Pos.CENTER);
        grid.setPadding(new Insets(14, 0, 0, 0));

        for (int i = 0; i < avatarOptions.length; i++) {
            String avatar = avatarOptions[i];
            Button option = new Button(avatar);
            option.getStyleClass().add("emoji-option");
            if (avatar.equals(currentAvatar)) {
                option.getStyleClass().add("emoji-option-selected");
            }
            option.setOnMouseEntered(event -> preview.setText(avatar));
            option.setOnAction(event -> {
                dialog.setResult(avatar);
                dialog.close();
            });
            grid.add(option, i % 8, i / 8);
        }

        VBox content = new VBox(12, header, grid);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);
        dialog.showAndWait().ifPresent(avatar -> connection.send("SET_AVATAR", avatar));
    }

    private void handleServerMessage(String[] message) {
        switch (message[0]) {
            case "REGISTER_OK" -> showInfo("User registered. You can log in now.");
            case "REGISTER_FAIL", "LOGIN_FAIL", "ERROR" -> showError(message.length > 1 ? message[1] : "Error");
            case "LOGIN_OK" -> {
                currentUser = message[1];
                currentAvatar = message.length > 2 ? message[2] : "🙂";
                userAvatars.put(currentUser, currentAvatar);
                setSceneAnimated(createScene(chatView(), 920, 620), false);
                connection.send("USERS");
                connection.send("ALL_USERS");
            }
            case "USERS" -> updateUsers(message.length > 1 ? message[1] : "");
            case "ALL_USERS" -> updateAllUsers(message.length > 1 ? message[1] : "");
            case "CONTACT_OK" -> {
                String contact = message.length > 1 ? message[1] : "";
                addContactToChats(contact);
                userList.getSelectionModel().select(contact);
                connection.send("HISTORY", contact);
            }
            case "AVATAR_OK" -> {
                currentAvatar = message.length > 1 ? message[1] : currentAvatar;
                userAvatars.put(currentUser, currentAvatar);
                if (currentAvatarButton != null) {
                    currentAvatarButton.setText(currentAvatar);
                }
            }
            case "HISTORY" -> setHistory(message);
            case "MESSAGE" -> addMessageFromServer(message, true);
            case "MESSAGE_SENT" -> addMessageFromServer(message, false);
            case "MESSAGE_EDITED" -> updateMessageText(parseMessageId(message.length > 1 ? message[1] : ""), message.length > 2 ? message[2] : "");
            case "MESSAGE_DELETED" -> removeMessage(parseMessageId(message.length > 1 ? message[1] : ""));
            case "READ" -> markConversationRead(message.length > 1 ? message[1] : "");
            default -> {
            }
        }
    }

    private String avatarFor(String user) {
        return userAvatars.getOrDefault(user, "🙂");
    }

    private void addMessageFromServer(String[] message, boolean incoming) {
        boolean hasId = message.length > 3 && isLong(message[2]);
        String chatUser = message.length > 1 ? message[1] : "";
        long id = hasId ? parseMessageId(message[2]) : 0L;
        String sender = incoming ? chatUser : currentUser;
        String body = hasId ? message[3] : (message.length > 2 ? message[2] : "");
        String createdAt = hasId
                ? (message.length > 4 ? message[4] : Instant.now().toString())
                : (message.length > 3 ? message[3] : Instant.now().toString());
        boolean read = hasId
                ? (message.length > 5 && Boolean.parseBoolean(message[5]))
                : (message.length > 4 && Boolean.parseBoolean(message[4]));
        String type = hasId
                ? (message.length > 6 ? message[6] : "TEXT")
                : (message.length > 5 ? message[5] : "TEXT");
        String fileName = hasId
                ? (message.length > 7 ? message[7] : "")
                : (message.length > 6 ? message[6] : "");
        String fileData = hasId
                ? (message.length > 8 ? message[8] : "")
                : (message.length > 7 ? message[7] : "");

        addMessage(chatUser, id, sender, body, createdAt, read, type, fileName, fileData, incoming);
    }

    private boolean isLong(String value) {
        try {
            Long.parseLong(value);
            return true;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private long parseMessageId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private void updateUsers(String userCsv) {
        List<String> orderedUsers = new ArrayList<>();
        Arrays.stream(userCsv.split(","))
                .filter(entry -> !entry.isBlank())
                .forEach(entry -> {
                    String[] parts = entry.split("\\|", 2);
                    String username = parts[0];
                    String avatar = parts.length > 1 ? parts[1] : "🙂";
                    userAvatars.put(username, avatar);
                    if (!username.equals(currentUser)) {
                        orderedUsers.add(username);
                    } else {
                        currentAvatar = avatar;
                    }
                });

        if (!users.equals(orderedUsers)) {
            users.setAll(orderedUsers);
        }

        if (currentAvatarButton != null) {
            currentAvatarButton.setText(currentAvatar);
        }
        userList.refresh();
    }

    private void updateAllUsers(String userCsv) {
        List<String> knownUsers = new ArrayList<>();
        Arrays.stream(userCsv.split(","))
                .filter(entry -> !entry.isBlank())
                .forEach(entry -> {
                    String[] parts = entry.split("\\|", 2);
                    String username = parts[0];
                    String avatar = parts.length > 1 ? parts[1] : "🙂";
                    userAvatars.put(username, avatar);
                    if (!username.equals(currentUser)) {
                        knownUsers.add(username);
                    } else {
                        currentAvatar = avatar;
                    }
                });
        allKnownUsers.setAll(knownUsers);
        if (currentAvatarButton != null) {
            currentAvatarButton.setText(currentAvatar);
        }
    }

    private void addContactToChats(String contact) {
        if (contact == null || contact.isBlank() || contact.equals(currentUser) || users.contains(contact)) {
            return;
        }
        users.add(0, contact);
        applyUserFilter(searchField.getText());
        userList.refresh();
    }

    private void showAddContactDialog() {
        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("Add chat");
        dialog.setHeaderText(null);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);
        dialog.getDialogPane().getStyleClass().add("contact-dialog");
        dialog.getDialogPane().getStylesheets().add(getClass().getResource("/styles/app.css").toExternalForm());
        if (darkTheme) {
            dialog.getDialogPane().getStyleClass().add("dark-theme");
        }

        TextField search = new TextField();
        search.setPromptText("Find user");
        search.getStyleClass().add("search-field");

        ObservableList<String> candidates = FXCollections.observableArrayList();
        FilteredList<String> filteredCandidates = new FilteredList<>(candidates);
        ListView<String> contactList = new ListView<>(filteredCandidates);
        contactList.getStyleClass().add("chat-list");
        contactList.setPrefHeight(300);
        contactList.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(String user, boolean empty) {
                super.updateItem(user, empty);
                if (empty || user == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }

                Label avatar = new Label(avatarFor(user));
                avatar.getStyleClass().add("avatar");
                Label name = new Label(user);
                name.getStyleClass().add("chat-name");
                HBox row = new HBox(10, avatar, name);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("chat-row");
                setGraphic(row);
            }
        });

        candidates.setAll(allKnownUsers.stream()
                .filter(user -> !users.contains(user))
                .sorted(String::compareToIgnoreCase)
                .toList());
        search.textProperty().addListener((observable, oldValue, value) -> {
            String needle = value == null ? "" : value.trim().toLowerCase();
            filteredCandidates.setPredicate(user -> needle.isEmpty() || user.toLowerCase().contains(needle));
        });

        Label title = new Label("New chat");
        title.getStyleClass().add("avatar-dialog-title");
        Label subtitle = new Label("Choose a user to add them to your chat list");
        subtitle.getStyleClass().add("avatar-dialog-subtitle");
        VBox content = new VBox(12, title, subtitle, search, contactList);
        content.setPadding(new Insets(8));
        dialog.getDialogPane().setContent(content);

        contactList.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                String selected = contactList.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    dialog.setResult(selected);
                    dialog.close();
                }
            }
        });
        contactList.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                String selected = contactList.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    dialog.setResult(selected);
                    dialog.close();
                }
            }
        });

        dialog.showAndWait().ifPresent(contact -> connection.send("ADD_CONTACT", contact));
    }

    private void applyUserFilter(String value) {
        String needle = value == null ? "" : value.trim().toLowerCase();
        filteredUsers.setPredicate(user -> needle.isEmpty() || user.toLowerCase().contains(needle));
    }

    private void sendMessage() {
        String recipient = userList.getSelectionModel().getSelectedItem();
        String body = messageField.getText();
        if (recipient == null || body == null || body.isBlank()) {
            return;
        }

        connection.send("MESSAGE", recipient, body.trim());
        messageField.clear();
    }

    private void chooseAndSendImage() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose photo");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp"));
        java.io.File file = chooser.showOpenDialog(primaryStage);
        if (file != null) {
            sendAttachment(file.toPath(), "IMAGE");
        }
    }

    private void chooseAndSendFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose file");
        java.io.File file = chooser.showOpenDialog(primaryStage);
        if (file != null) {
            sendAttachment(file.toPath(), "FILE");
        }
    }

    private void sendAttachment(Path path, String type) {
        String recipient = userList.getSelectionModel().getSelectedItem();
        if (recipient == null) {
            showError("Choose a chat first");
            return;
        }

        try {
            byte[] bytes = Files.readAllBytes(path);
            if (bytes.length > MAX_ATTACHMENT_BYTES) {
                showError("File is too large. Maximum size is 5 MB.");
                return;
            }

            String caption = messageField.getText() == null ? "" : messageField.getText().trim();
            connection.send("ATTACHMENT",
                    recipient,
                    type,
                    path.getFileName().toString(),
                    Base64.getEncoder().encodeToString(bytes),
                    caption);
            messageField.clear();
        } catch (IOException ex) {
            showError("Could not read file: " + ex.getMessage());
        }
    }

    private void toggleRecording() {
        if (recording) {
            stopRecording();
        } else {
            startRecording();
        }
    }

    private void startRecording() {
        String recipient = userList.getSelectionModel().getSelectedItem();
        if (recipient == null) {
            showError("Choose a chat first");
            return;
        }

        try {
            AudioFormat format = voiceFormat();
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
            recordingLine = (TargetDataLine) AudioSystem.getLine(info);
            recordingLine.open(format);
            recordingLine.start();
            recordingBuffer = new ByteArrayOutputStream();
            recording = true;
            voiceButton.setText("■");
            voiceButton.getStyleClass().add("recording-button");

            recordingThread = new Thread(() -> {
                byte[] buffer = new byte[4096];
                while (recording && recordingLine != null) {
                    int read = recordingLine.read(buffer, 0, buffer.length);
                    if (read > 0) {
                        recordingBuffer.write(buffer, 0, read);
                    }
                }
            }, "voice-recorder");
            recordingThread.setDaemon(true);
            recordingThread.start();
        } catch (Exception ex) {
            showError("Could not start recording: " + ex.getMessage());
        }
    }

    private void stopRecording() {
        recording = false;
        if (recordingLine != null) {
            recordingLine.stop();
            recordingLine.close();
        }
        voiceButton.setText("🎙");
        voiceButton.getStyleClass().remove("recording-button");

        try {
            byte[] wav = wavBytes(recordingBuffer.toByteArray(), voiceFormat());
            if (wav.length > MAX_ATTACHMENT_BYTES) {
                showError("Voice message is too long. Maximum size is 5 MB.");
                return;
            }
            String recipient = userList.getSelectionModel().getSelectedItem();
            String fileName = "voice-" + System.currentTimeMillis() + ".wav";
            connection.send("ATTACHMENT", recipient, "VOICE", fileName, Base64.getEncoder().encodeToString(wav), "");
        } catch (IOException ex) {
            showError("Could not save voice message: " + ex.getMessage());
        } finally {
            recordingLine = null;
            recordingBuffer = null;
        }
    }

    private AudioFormat voiceFormat() {
        return new AudioFormat(16000.0f, 16, 1, true, false);
    }

    private byte[] wavBytes(byte[] rawAudio, AudioFormat format) throws IOException {
        try (ByteArrayInputStream raw = new ByteArrayInputStream(rawAudio);
             AudioInputStream audioInput = new AudioInputStream(raw, format, rawAudio.length / format.getFrameSize());
             ByteArrayOutputStream wav = new ByteArrayOutputStream()) {
            AudioSystem.write(audioInput, AudioFileFormat.Type.WAVE, wav);
            return wav.toByteArray();
        }
    }

    private void setHistory(String[] message) {
        if (message.length < 2) {
            return;
        }

        String chatUser = message[1];
        ObservableList<ChatMessage> conversation = FXCollections.observableArrayList();
        if (message.length > 2 && !message[2].isBlank()) {
            Arrays.stream(message[2].split("\n"))
                    .map(this::parseHistoryLine)
                    .forEach(conversation::add);
        }

        conversations.put(chatUser, conversation);
        loadedConversations.add(chatUser);
        if (chatUser.equals(selectedUser)) {
            renderConversation(chatUser, false);
        }
        userList.refresh();
    }

    private ChatMessage parseHistoryLine(String line) {
        String[] fields = line.split(FIELD_SEPARATOR, 8);
        if (fields.length == 8 && isLong(fields[0])) {
            return new ChatMessage(parseMessageId(fields[0]), fields[1], fields[7], fields[2],
                    Boolean.parseBoolean(fields[3]), fields[4], fields[5], fields[6]);
        }
        if (fields.length == 7) {
            return new ChatMessage(0L, fields[0], fields[6], fields[1], Boolean.parseBoolean(fields[2]), fields[3], fields[4], fields[5]);
        }

        int separator = line.indexOf(": ");
        if (separator < 0) {
            return new ChatMessage(0L, "", line, Instant.now().toString(), false, "TEXT", "", "");
        }
        return new ChatMessage(0L, line.substring(0, separator), line.substring(separator + 2), Instant.now().toString(), false, "TEXT", "", "");
    }

    private void addMessage(String chatUser, long id, String sender, String body, String createdAt, boolean read,
                            String type, String fileName, String fileData, boolean incoming) {
        conversations
                .computeIfAbsent(chatUser, ignored -> FXCollections.observableArrayList())
                .add(new ChatMessage(id, sender, body, createdAt, read, type, fileName, fileData));

        addContactToChats(chatUser);
        moveChatToTop(chatUser);

        if (chatUser.equals(selectedUser)) {
            unreadCounts.remove(chatUser);
            chatSubtitle.setText(messageCountText(conversations.get(chatUser).size()));
            appendVisibleMessage(new ChatMessage(id, sender, body, createdAt, read, type, fileName, fileData));
            if (incoming) {
                connection.send("MARK_READ", chatUser);
            }
        } else if (incoming) {
            unreadCounts.merge(chatUser, 1, Integer::sum);
        }
        userList.refresh();
    }

    private void markConversationRead(String chatUser) {
        ObservableList<ChatMessage> conversation = conversations.get(chatUser);
        if (conversation == null) {
            return;
        }

        for (int i = 0; i < conversation.size(); i++) {
            ChatMessage message = conversation.get(i);
            if (message.sender().equals(currentUser) && !message.read()) {
                conversation.set(i, new ChatMessage(message.id(), message.sender(), message.body(), message.createdAt(), true,
                        message.type(), message.fileName(), message.fileData()));
            }
        }

        if (chatUser.equals(selectedUser)) {
            renderConversation(chatUser, false);
        }
        userList.refresh();
    }

    private void updateMessageText(long messageId, String newBody) {
        if (messageId <= 0) {
            return;
        }
        String changedChat = null;
        for (Map.Entry<String, ObservableList<ChatMessage>> entry : conversations.entrySet()) {
            ObservableList<ChatMessage> conversation = entry.getValue();
            for (int i = 0; i < conversation.size(); i++) {
                ChatMessage message = conversation.get(i);
                if (message.id() == messageId) {
                    conversation.set(i, new ChatMessage(message.id(), message.sender(), newBody, message.createdAt(),
                            message.read(), message.type(), message.fileName(), message.fileData()));
                    changedChat = entry.getKey();
                    break;
                }
            }
            if (changedChat != null) {
                break;
            }
        }
        if (changedChat != null) {
            if (changedChat.equals(selectedUser)) {
                renderConversation(changedChat, false);
            }
            userList.refresh();
        }
    }

    private void removeMessage(long messageId) {
        if (messageId <= 0) {
            return;
        }
        String changedChat = null;
        for (Map.Entry<String, ObservableList<ChatMessage>> entry : conversations.entrySet()) {
            boolean removed = entry.getValue().removeIf(message -> message.id() == messageId);
            if (removed) {
                changedChat = entry.getKey();
                break;
            }
        }
        if (changedChat != null) {
            if (changedChat.equals(selectedUser)) {
                renderConversation(changedChat, false);
            }
            userList.refresh();
        }
    }

    private void showMessageMenu(ChatMessage message, Node target, double screenX, double screenY) {
        if (message.id() <= 0 || !message.sender().equals(currentUser)) {
            return;
        }

        ContextMenu menu = new ContextMenu();
        if ("TEXT".equals(message.type())) {
            MenuItem edit = new MenuItem("Edit");
            edit.setOnAction(event -> editMessage(message));
            menu.getItems().add(edit);
        }
        MenuItem delete = new MenuItem("Delete");
        delete.setOnAction(event -> connection.send("DELETE_MESSAGE", String.valueOf(message.id())));
        menu.getItems().add(delete);
        menu.show(target, screenX, screenY);
    }

    private void editMessage(ChatMessage message) {
        TextInputDialog dialog = new TextInputDialog(message.body());
        dialog.setTitle("Edit message");
        dialog.setHeaderText(null);
        dialog.setContentText("Message");
        dialog.getDialogPane().getStylesheets().add(getClass().getResource("/styles/app.css").toExternalForm());
        if (darkTheme) {
            dialog.getDialogPane().getStyleClass().add("dark-theme");
        }
        dialog.showAndWait()
                .map(String::trim)
                .filter(text -> !text.isBlank() && !text.equals(message.body()))
                .ifPresent(text -> connection.send("EDIT_MESSAGE", String.valueOf(message.id()), text));
    }

    private void moveChatToTop(String chatUser) {
        int index = users.indexOf(chatUser);
        if (index > 0) {
            users.remove(index);
            users.add(0, chatUser);
        } else if (index < 0 && chatUser != null && !chatUser.isBlank()) {
            users.add(0, chatUser);
        }
    }

    private void renderConversation(String chatUser, boolean animate) {
        messagesBox.getChildren().clear();
        ObservableList<ChatMessage> conversation = conversations.get(chatUser);
        if (conversation == null || conversation.isEmpty()) {
            chatSubtitle.setText("No messages yet");
            renderEmptyState();
            return;
        }

        chatSubtitle.setText(messageCountText(conversation.size()));
        LocalDate lastDate = null;
        for (ChatMessage message : conversation) {
            LocalDate messageDate = messageDate(message);
            if (!messageDate.equals(lastDate)) {
                messagesBox.getChildren().add(dateSeparator(messageDate));
                lastDate = messageDate;
            }
            messagesBox.getChildren().add(messageBubble(message));
        }
        if (animate) {
            animateNode(messagesBox, 0, 12, 0.98, 170);
        }
        scrollToBottom();
    }

    private void appendVisibleMessage(ChatMessage message) {
        if (messagesBox.getChildren().size() == 1
                && messagesBox.getChildren().get(0).getStyleClass().contains("empty-wrapper")) {
            messagesBox.getChildren().clear();
        }

        ObservableList<ChatMessage> conversation = conversations.get(selectedUser);
        if (conversation != null) {
            int currentIndex = conversation.size() - 1;
            LocalDate currentDate = messageDate(message);
            LocalDate previousDate = currentIndex > 0 ? messageDate(conversation.get(currentIndex - 1)) : null;
            if (!currentDate.equals(previousDate)) {
                messagesBox.getChildren().add(dateSeparator(currentDate));
            }
        }

        HBox bubble = messageBubble(message);
        bubble.setOpacity(0);
        bubble.setTranslateY(10);
        bubble.setScaleX(0.98);
        bubble.setScaleY(0.98);
        messagesBox.getChildren().add(bubble);

        FadeTransition fade = new FadeTransition(Duration.millis(140), bubble);
        fade.setFromValue(0);
        fade.setToValue(1);
        TranslateTransition slide = new TranslateTransition(Duration.millis(170), bubble);
        slide.setFromY(10);
        slide.setToY(0);
        ScaleTransition scale = new ScaleTransition(Duration.millis(170), bubble);
        scale.setFromX(0.98);
        scale.setFromY(0.98);
        scale.setToX(1);
        scale.setToY(1);
        new ParallelTransition(fade, slide, scale).play();

        scrollToBottom();
    }

    private void scrollToBottom() {
        Platform.runLater(() -> {
            messagesScroll.layout();
            messagesScroll.setVvalue(1.0);

            PauseTransition afterLayout = new PauseTransition(Duration.millis(40));
            afterLayout.setOnFinished(event -> messagesScroll.setVvalue(1.0));
            afterLayout.play();
        });
    }

    private void setSceneAnimated(Scene scene, boolean firstScene) {
        primaryStage.setScene(scene);
        if (!firstScene) {
            animateNode(scene.getRoot(), 0, 14, 0.985, 190);
        }
    }

    private void animateNode(Node node, double fromX, double fromY, double fromScale, int millis) {
        node.setOpacity(0);
        node.setTranslateX(fromX);
        node.setTranslateY(fromY);
        node.setScaleX(fromScale);
        node.setScaleY(fromScale);

        FadeTransition fade = new FadeTransition(Duration.millis(millis), node);
        fade.setFromValue(0);
        fade.setToValue(1);

        TranslateTransition slide = new TranslateTransition(Duration.millis(millis), node);
        slide.setFromX(fromX);
        slide.setFromY(fromY);
        slide.setToX(0);
        slide.setToY(0);

        ScaleTransition scale = new ScaleTransition(Duration.millis(millis), node);
        scale.setFromX(fromScale);
        scale.setFromY(fromScale);
        scale.setToX(1);
        scale.setToY(1);

        new ParallelTransition(fade, slide, scale).play();
    }

    private void renderEmptyState() {
        messagesBox.getChildren().clear();
        Label empty = new Label(selectedUser == null ? "Choose a user on the left" : "No messages yet");
        empty.getStyleClass().add("empty-state");
        StackPane wrapper = new StackPane(empty);
        wrapper.getStyleClass().add("empty-wrapper");
        wrapper.setMinHeight(360);
        messagesBox.getChildren().add(wrapper);
    }

    private HBox messageBubble(ChatMessage message) {
        boolean mine = message.sender().equals(currentUser);
        VBox content = attachmentContent(message, mine);

        Label meta = new Label(messageTime(message) + (mine ? "  " + (message.read() ? "●●" : "●") : ""));
        meta.getStyleClass().add(mine ? "message-meta-out" : "message-meta-in");

        VBox bubbleContent = new VBox(6, content, meta);
        bubbleContent.setMaxWidth(430);
        bubbleContent.getStyleClass().add(mine ? "bubble-out" : "bubble-in");

        HBox row = new HBox(8);
        if (mine) {
            row.getChildren().add(bubbleContent);
        } else {
            Label avatar = new Label(avatarFor(message.sender()));
            avatar.getStyleClass().add("message-avatar");
            row.getChildren().addAll(avatar, bubbleContent);
        }
        row.getStyleClass().add("message-row");
        row.setAlignment(mine ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        row.setOnContextMenuRequested(event -> {
            showMessageMenu(message, row, event.getScreenX(), event.getScreenY());
            event.consume();
        });
        return row;
    }

    private VBox attachmentContent(ChatMessage message, boolean mine) {
        VBox content = new VBox(6);
        String type = message.type() == null ? "TEXT" : message.type();

        if ("IMAGE".equals(type)) {
            try {
                byte[] bytes = Base64.getDecoder().decode(message.fileData());
                ImageView preview = new ImageView(new Image(new ByteArrayInputStream(bytes)));
                preview.setFitWidth(260);
                preview.setPreserveRatio(true);
                preview.getStyleClass().add("image-preview");
                content.getChildren().add(preview);
            } catch (IllegalArgumentException ex) {
                content.getChildren().add(textLabel("Could not open photo", mine));
            }
        } else if ("FILE".equals(type)) {
            Button save = new Button("Download " + message.fileName());
            save.getStyleClass().add("file-message-button");
            save.setOnAction(event -> saveAttachment(message));
            content.getChildren().add(save);
        } else if ("VOICE".equals(type)) {
            Button play = new Button("▶ Voice message");
            play.getStyleClass().add("file-message-button");
            play.setOnAction(event -> playVoice(message));
            content.getChildren().add(play);
        }

        if (!message.body().isBlank() || "TEXT".equals(type)) {
            content.getChildren().add(textLabel(message.body(), mine));
        }
        return content;
    }

    private Label textLabel(String text, boolean mine) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMaxWidth(430);
        label.getStyleClass().add(mine ? "message-text-out" : "message-text-in");
        return label;
    }

    private void saveAttachment(ChatMessage message) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save file");
        chooser.setInitialFileName(message.fileName().isBlank() ? "attachment" : message.fileName());
        java.io.File target = chooser.showSaveDialog(primaryStage);
        if (target == null) {
            return;
        }

        try {
            Files.write(target.toPath(), Base64.getDecoder().decode(message.fileData()));
        } catch (IOException | IllegalArgumentException ex) {
            showError("Could not save file: " + ex.getMessage());
        }
    }

    private void playVoice(ChatMessage message) {
        try {
            byte[] bytes = Base64.getDecoder().decode(message.fileData());
            AudioInputStream stream = AudioSystem.getAudioInputStream(new ByteArrayInputStream(bytes));
            Clip clip = AudioSystem.getClip();
            clip.open(stream);
            clip.start();
        } catch (Exception ex) {
            showError("Could not play voice message: " + ex.getMessage());
        }
    }

    private StackPane dateSeparator(LocalDate date) {
        Label label = new Label(dateLabel(date));
        label.getStyleClass().add("date-separator-label");
        StackPane wrapper = new StackPane(label);
        wrapper.getStyleClass().add("date-separator");
        return wrapper;
    }

    private String dateLabel(LocalDate date) {
        LocalDate today = LocalDate.now();
        if (date.equals(today)) {
            return "Today";
        }
        if (date.equals(today.minusDays(1))) {
            return "Yesterday";
        }
        return date.format(DATE_FORMAT);
    }

    private LocalDate messageDate(ChatMessage message) {
        return Instant.parse(message.createdAt()).atZone(LOCAL_ZONE).toLocalDate();
    }

    private String messageTime(ChatMessage message) {
        LocalTime time = Instant.parse(message.createdAt()).atZone(LOCAL_ZONE).toLocalTime();
        return time.format(TIME_FORMAT);
    }

    private String lastPreview(String user) {
        ObservableList<ChatMessage> conversation = conversations.get(user);
        if (conversation == null || conversation.isEmpty()) {
            return "No messages";
        }
        ChatMessage last = conversation.get(conversation.size() - 1);
        String prefix = last.sender().equals(currentUser) ? "You: " : "";
        String preview = prefix + previewText(last);
        return preview.length() > 34 ? preview.substring(0, 31) + "..." : preview;
    }

    private String previewText(ChatMessage message) {
        return switch (message.type()) {
            case "IMAGE" -> message.body().isBlank() ? "Photo" : "Photo: " + message.body();
            case "FILE" -> "File: " + message.fileName();
            case "VOICE" -> "Voice message";
            default -> message.body();
        };
    }

    private String messageCountText(int count) {
        if (count == 1) {
            return count + " message";
        }
        return count + " messages";
    }

    private Scene createScene(javafx.scene.Parent root, double width, double height) {
        Scene scene = new Scene(root, width, height);
        scene.getStylesheets().add(getClass().getResource("/styles/app.css").toExternalForm());
        applyTheme(scene);
        scene.setOnKeyPressed(event -> {
            if (event.isControlDown() && event.getCode() == KeyCode.K) {
                searchField.requestFocus();
                event.consume();
            } else if (event.getCode() == KeyCode.ESCAPE && searchField.isFocused()) {
                searchField.clear();
                userList.requestFocus();
                event.consume();
            }
        });
        return scene;
    }

    private void applyTheme(Scene scene) {
        if (scene == null) {
            return;
        }
        if (darkTheme) {
            if (!scene.getRoot().getStyleClass().contains("dark-theme")) {
                scene.getRoot().getStyleClass().add("dark-theme");
            }
        } else {
            scene.getRoot().getStyleClass().remove("dark-theme");
        }
    }

    private void showInfo(String text) {
        new Alert(Alert.AlertType.INFORMATION, text).showAndWait();
    }

    private void showError(String text) {
        new Alert(Alert.AlertType.ERROR, text).showAndWait();
    }

    public static void main(String[] args) {
        launch(args);
    }

    private record ChatMessage(long id, String sender, String body, String createdAt, boolean read,
                               String type, String fileName, String fileData) {
    }
}
