package com.example.messenger.server;

public interface ServerEventListener {
    default void onLog(String message) {
    }

    default void onUsersChanged() {
    }

    default void onMessageSaved(String sender, String recipient, String body) {
    }
}
