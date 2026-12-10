package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.enums.SessionSendResult;
import java.util.UUID;

public interface ExactSessionSender {

    SessionSendResult send(
            UUID targetAccountId,
            String targetStompSessionId,
            Object payload
    );

    SessionSendResult sendToQueue(
            UUID targetAccountId,
            String targetStompSessionId,
            String queueDestination,
            Object payload
    );

    int broadcastToAccount(
            UUID targetAccountId,
            String queueDestination,
            Object payload
    );

    int broadcastToAccountExcept(
            UUID targetAccountId,
            String excludedStompSessionId,
            String queueDestination,
            Object payload
    );
}
