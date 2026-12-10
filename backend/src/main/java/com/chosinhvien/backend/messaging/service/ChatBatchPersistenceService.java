package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;
import java.util.List;

public interface ChatBatchPersistenceService {
    int persistBatch(List<ChatPersistEnvelope> batch);
}
