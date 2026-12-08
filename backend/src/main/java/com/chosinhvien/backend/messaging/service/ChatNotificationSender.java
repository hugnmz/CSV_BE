package com.chosinhvien.backend.messaging.service;

import java.util.UUID;

public interface ChatNotificationSender {
    void send(UUID account, String destination, Object payload);
}
