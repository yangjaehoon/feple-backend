package com.feple.feple_backend.notification.service;

import java.util.List;

public interface PushNotificationClient {
    void sendMulticast(List<String> tokens, PushMessage message);
}
