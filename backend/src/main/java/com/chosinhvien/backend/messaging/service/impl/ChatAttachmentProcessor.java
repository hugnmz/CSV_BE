package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.service.*;
import com.chosinhvien.backend.messaging.service.ChatAttachmentStorage.ObjectRef;
import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import java.io.InputStream;
import java.nio.file.*;
import java.util.UUID;

/** Re-reads/hash-checks quarantine bytes, scans them, then writes a distinct immutable serving key. */
@Service @RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ChatAttachmentProcessor {
    private final ChatAttachmentStateService states;
    private final ChatAttachmentStorage storage;
    private final ChatAttachmentScanner scanner;

    public void process(UUID id) {
        var current = states.maintenance(id);
        try {
            if (current.getCandidateKey() != null && current.getState() != ChatAttachmentState.SCANNING) {
                storage.delete(new ObjectRef(current.getCandidateKey(), null));
                states.deleted(id, current.getCandidateKey());
            }
            if (current.getState() == ChatAttachmentState.CANCELLED || current.getState() == ChatAttachmentState.REJECTED) {
                if (current.getObjectKey() != null) {
                    storage.delete(new ObjectRef(current.getObjectKey(), current.getObjectVersion()));
                    states.deleted(id, current.getObjectKey());
                }
                return;
            }
        } catch (java.io.IOException unavailable) { return; }
        if (current.getState() != ChatAttachmentState.QUARANTINED) return;
        var work = states.beginScan(id);
        if (work == null) return;
        Path temporary = null;
        ObjectRef serving = null;
        boolean committed = false;
        try {
            var attachment = work.attachment();
            temporary = Files.createTempFile("csv-chat-scan-", ".bin");
            try (InputStream input = storage.read(new ObjectRef(attachment.getObjectKey(), attachment.getObjectVersion()))) {
                ChatAttachmentContent.spool(input, temporary, attachment.getSizeBytes(), attachment.getSha256());
            }
            ChatAttachmentContent.contentType(temporary, attachment.getDeclaredType());
            if (scanner.scan(temporary) == ChatAttachmentScanner.Verdict.INFECTED) {
                states.scanned(id, work.token(), null, true);
                return;
            }
            serving = new ObjectRef(attachment.getCandidateKey(), null);
            serving = storage.write(attachment.getCandidateKey(), temporary);
            states.scanned(id, work.token(), serving, false);
            committed = true;
        } catch (com.chosinhvien.backend.common.exception.BaseBusinessException invalid) {
            if (invalid.getErrorCode() == com.chosinhvien.backend.common.exception.ErrorCode.CHAT_ATTACHMENT_INVALID) {
                states.scanned(id, work.token(), null, true);
            } else states.scanFailed(id, work.token());
        } catch (Exception unavailableOrInvalid) {
            states.scanFailed(id, work.token());
        } finally {
            try {
                if (!committed && serving != null) states.retainUncommittedObject(id, serving, true);
            } finally { ChatAttachmentServiceImpl.deleteTemporary(temporary); }
        }
    }
}
