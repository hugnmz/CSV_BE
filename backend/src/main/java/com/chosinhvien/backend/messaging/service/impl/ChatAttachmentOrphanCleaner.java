package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.entity.ChatAttachmentOrphan;
import com.chosinhvien.backend.messaging.repository.ChatAttachmentOrphanRepository;
import com.chosinhvien.backend.messaging.repository.ChatAttachmentRepository;
import com.chosinhvien.backend.messaging.service.ChatAttachmentStorage;
import com.chosinhvien.backend.messaging.service.model.StorageObjectRef;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ChatAttachmentOrphanCleaner {

    private final ChatAttachmentOrphanRepository orphans;
    private final ChatAttachmentRepository attachments;
    private final ChatAttachmentStorage storage;

    public void drain() {
        for (ChatAttachmentOrphan orphan : orphans.findFirst8ByOrderByCreatedAtAsc()) {
            if (attachments.existsByObjectKeyOrCandidateKey(orphan.getObjectKey(), orphan.getObjectKey())) {
                continue;
            }

            try {
                storage.delete(new StorageObjectRef(orphan.getObjectKey(), null));
                orphans.deleteById(orphan.getObjectKey());
            } catch (IOException unavailable) {
                log.warn("Private attachment {} orphan cleanup deferred", orphan.getAttachmentId());
            }
        }
    }
}
