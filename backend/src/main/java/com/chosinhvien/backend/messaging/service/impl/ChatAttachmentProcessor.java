package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.common.exception.BaseBusinessException;
import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import com.chosinhvien.backend.messaging.enums.AttachmentScanVerdict;
import com.chosinhvien.backend.messaging.service.ChatAttachmentScanner;
import com.chosinhvien.backend.messaging.service.ChatAttachmentStorage;
import com.chosinhvien.backend.messaging.service.model.AttachmentWork;
import com.chosinhvien.backend.messaging.service.model.StorageObjectRef;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ChatAttachmentProcessor {

    private final ChatAttachmentStateService states;
    private final ChatAttachmentStorage storage;
    private final ChatAttachmentScanner scanner;

    public void process(UUID id) {
        ChatAttachment current = states.maintenance(id);

        try {
            if (current.getCandidateKey() != null && current.getState() != ChatAttachmentState.SCANNING) {
                storage.delete(new StorageObjectRef(current.getCandidateKey(), null));
                states.deleted(id, current.getCandidateKey());
            }

            if (current.getState() == ChatAttachmentState.CANCELLED
                    || current.getState() == ChatAttachmentState.REJECTED) {
                if (current.getObjectKey() != null) {
                    storage.delete(new StorageObjectRef(current.getObjectKey(), current.getObjectVersion()));
                    states.deleted(id, current.getObjectKey());
                }
                return;
            }
        } catch (IOException unavailable) {
            return;
        }

        if (current.getState() != ChatAttachmentState.QUARANTINED) {
            return;
        }

        AttachmentWork work = states.beginScan(id);
        if (work == null) {
            return;
        }

        Path temporary = null;
        StorageObjectRef serving = null;
        boolean committed = false;

        try {
            ChatAttachment attachment = work.attachment();
            temporary = Files.createTempFile("csv-chat-scan-", ".bin");

            try (InputStream input = storage.read(
                    new StorageObjectRef(attachment.getObjectKey(), attachment.getObjectVersion())
            )) {
                ChatAttachmentContent.spool(input, temporary, attachment.getSizeBytes(), attachment.getSha256());
            }

            ChatAttachmentContent.contentType(temporary, attachment.getDeclaredType());

            if (scanner.scan(temporary) == AttachmentScanVerdict.INFECTED) {
                states.scanned(id, work.token(), null, true);
                return;
            }

            serving = new StorageObjectRef(attachment.getCandidateKey(), null);
            serving = storage.write(attachment.getCandidateKey(), temporary);
            states.scanned(id, work.token(), serving, false);
            committed = true;
        } catch (BaseBusinessException invalid) {
            if (invalid.getErrorCode() == ErrorCode.CHAT_ATTACHMENT_INVALID) {
                states.scanned(id, work.token(), null, true);
            } else {
                states.scanFailed(id, work.token());
            }
        } catch (Exception unavailableOrInvalid) {
            states.scanFailed(id, work.token());
        } finally {
            try {
                if (!committed && serving != null) {
                    states.retainUncommittedObject(id, serving, true);
                }
            } finally {
                ChatAttachmentServiceImpl.deleteTemporary(temporary);
            }
        }
    }
}
