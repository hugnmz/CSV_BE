package com.chosinhvien.backend.messaging.service.model;

import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;

public record SequencedPersistRow(
        ChatPersistEnvelope envelope,
        long sequenceNumber
) {
}
