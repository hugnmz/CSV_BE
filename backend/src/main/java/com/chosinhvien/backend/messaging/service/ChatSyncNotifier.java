package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.dto.response.ChatSyncNudgeEvent;
import java.util.Collection;
import java.util.UUID;

public interface ChatSyncNotifier {
    void notifyAfterCommit(Collection<UUID> recipientAccountIds, ChatSyncNudgeEvent event);
}
