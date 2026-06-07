package com.example.messenger.server;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.stream.Collectors;

public class ServerGuiApp extends Application {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final ObservableList<Database.Conversation> conversations = FXCollections.observableArrayList();
    private final ListView<Database.Conversation> conversationList = new ListView<>(conversations);
    private final TextArea messagesArea = new TextArea();
    private final TextArea logArea = new TextArea();
    private final Label statusLabel = new Label("Server is stopped");
    private final TextField portField = new TextField(String.valueOf(ServerApp.PORT));
    private MessengerServer server;

    @Override
    public void start(Stage stage) {
        stage.setTitle("Messenger Server");
        stage.getIcons().add(new Image(getClass().getResourceAsStream("/images/app-icon.png")));
        stage.setMinWidth(860);
        stage.setMinHeight(560);
        stage.setScene(createScene(layout(), 920, 620));
        stage.show();
        refreshConversations();
    }

    @Override
    public void stop() throws Exception {
        if (server != null && server.isRunning()) {
            server.stop();
        }
    }

    private BorderPane layout() {
        Button startButton = new Button("Start");
        Button stopButton = new Button("Stop");
        startButton.getStyleClass().add("primary-button");
        stopButton.getStyleClass().add("secondary-button");
        portField.setMaxWidth(100);

        startButton.setOnAction(event -> startServer());
        stopButton.setOnAction(event -> stopServer());

        HBox top = new HBox(10, new Label("Port"), portField, startButton, stopButton, statusLabel);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("server-toolbar");

        conversationList.getStyleClass().add("server-list");
        conversationList.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, conversation) -> {
            if (conversation != null) {
                showConversation(conversation);
            }
        });

        VBox left = new VBox(10, new Label("List of conversations"), conversationList);
        left.getStyleClass().add("server-sidebar");
        left.setPrefWidth(280);
        VBox.setVgrow(conversationList, Priority.ALWAYS);

        messagesArea.setEditable(false);
        messagesArea.setWrapText(true);
        messagesArea.getStyleClass().add("server-messages");
        logArea.setEditable(false);
        logArea.setPrefRowCount(5);
        logArea.getStyleClass().add("server-log");

        VBox center = new VBox(10, new Label("Conversation messages"), messagesArea, new Label("Server log"), logArea);
        center.getStyleClass().add("server-content");
        VBox.setVgrow(messagesArea, Priority.ALWAYS);

        BorderPane root = new BorderPane();
        root.getStyleClass().add("server-root");
        root.setTop(top);
        root.setLeft(left);
        root.setCenter(center);
        return root;
    }

    private void startServer() {
        if (server != null && server.isRunning()) {
            return;
        }

        try {
            int port = Integer.parseInt(portField.getText().trim());
            server = new MessengerServer(new ServerEventListener() {
                @Override
                public void onLog(String message) {
                    Platform.runLater(() -> appendLog(message));
                }

                @Override
                public void onUsersChanged() {
                    Platform.runLater(ServerGuiApp.this::refreshConversations);
                }

                @Override
                public void onMessageSaved(String sender, String recipient, String body) {
                    Platform.runLater(() -> {
                        refreshConversations();
                        Database.Conversation selected = conversationList.getSelectionModel().getSelectedItem();
                        if (selected != null && belongsTo(selected, sender, recipient)) {
                            showConversation(selected);
                        }
                    });
                }
            });
            server.start(port);
            statusLabel.setText("Server is running on port " + port);
            portField.setDisable(true);
            refreshConversations();
        } catch (NumberFormatException ex) {
            showError("Port must be a number");
        } catch (IOException | SQLException ex) {
            showError("Cannot start server: " + ex.getMessage());
        }
    }

    private void stopServer() {
        if (server == null || !server.isRunning()) {
            return;
        }

        try {
            server.stop();
            statusLabel.setText("Server is stopped");
            portField.setDisable(false);
        } catch (IOException ex) {
            showError("Cannot stop server: " + ex.getMessage());
        }
    }

    private void refreshConversations() {
        try {
            Database database = server != null ? server.database() : new Database();
            Database.Conversation selected = conversationList.getSelectionModel().getSelectedItem();
            conversations.setAll(database.conversations());
            if (selected != null && conversations.contains(selected)) {
                conversationList.getSelectionModel().select(selected);
            } else if (!conversations.isEmpty()) {
                conversationList.getSelectionModel().selectFirst();
            } else {
                messagesArea.clear();
            }
        } catch (SQLException ex) {
            appendLog("Cannot refresh conversations: " + ex.getMessage());
        }
    }

    private void showConversation(Database.Conversation conversation) {
        try {
            Database database = server != null ? server.database() : new Database();
            messagesArea.setText(database.history(conversation.firstUser(), conversation.secondUser()).stream()
                    .map(message -> message.createdAt() + "  " + message.sender() + ": " + serverPreview(message))
                    .collect(Collectors.joining("\n")));
        } catch (SQLException ex) {
            showError("Cannot load conversation: " + ex.getMessage());
        }
    }

    private String serverPreview(Database.MessageRecord message) {
        return switch (message.type()) {
            case "IMAGE" -> "[IMAGE] " + message.fileName() + (message.body().isBlank() ? "" : " - " + message.body());
            case "FILE" -> "[FILE] " + message.fileName();
            case "VOICE" -> "[VOICE] " + message.fileName();
            default -> message.body();
        };
    }

    private boolean belongsTo(Database.Conversation conversation, String first, String second) {
        return (conversation.firstUser().equals(first) && conversation.secondUser().equals(second))
                || (conversation.firstUser().equals(second) && conversation.secondUser().equals(first));
    }

    private void appendLog(String message) {
        logArea.appendText(LocalTime.now().format(TIME_FORMAT) + "  " + message + "\n");
    }

    private Scene createScene(javafx.scene.Parent root, double width, double height) {
        Scene scene = new Scene(root, width, height);
        scene.getStylesheets().add(getClass().getResource("/styles/app.css").toExternalForm());
        return scene;
    }

    private void showError(String text) {
        new Alert(Alert.AlertType.ERROR, text).showAndWait();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
