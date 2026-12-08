package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.common.exception.*;
import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import com.chosinhvien.backend.messaging.dto.request.ChatAttachmentCreateRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatAttachmentResponse;
import com.chosinhvien.backend.messaging.service.*;
import com.chosinhvien.backend.messaging.service.ChatAttachmentStorage.ObjectRef;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import java.io.*;
import java.nio.file.*;
import java.util.UUID;
import java.util.concurrent.Semaphore;

/** Orchestrates I/O; state service is the only component that mutates attachment rows. */
@Service @RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ChatAttachmentServiceImpl implements ChatAttachmentService {
    private final ChatAttachmentStateService states;
    private final ChatAttachmentStorage storage;
    private final Semaphore uploads = new Semaphore(4);
    private final Semaphore downloads = new Semaphore(8);

    @Override public ChatAttachmentResponse create(UUID account, UUID conversation, ChatAttachmentCreateRequest request) {
        return ChatAttachmentResponse.from(states.create(account, conversation, request));
    }
    @Override public ChatAttachmentResponse get(UUID account, UUID id) { return ChatAttachmentResponse.from(states.view(account, id)); }
    @Override public ChatAttachmentResponse cancel(UUID account, UUID id) { return ChatAttachmentResponse.from(states.cancel(account, id)); }

    @Override public ChatAttachmentResponse upload(UUID account, UUID id, InputStream content) {
        if (!uploads.tryAcquire()) throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_QUOTA);
        Path temporary = null;
        ChatAttachmentStateService.Work work = null;
        ObjectRef uploaded = null;
        boolean committed = false;
        try {
            work = states.beginUpload(account, id);
            temporary = Files.createTempFile("csv-chat-upload-", ".bin");
            var attachment = work.attachment();
            ChatAttachmentContent.spool(content, temporary, attachment.getSizeBytes(), attachment.getSha256());
            String type = ChatAttachmentContent.contentType(temporary, attachment.getDeclaredType());
            // A failed response does not prove PUT failed. Unknown versions are deleted
            // by key, including when cancellation already cleared the original intent.
            uploaded = new ObjectRef(attachment.getObjectKey(), null);
            uploaded = storage.write(attachment.getObjectKey(), temporary);
            var result = states.uploaded(id, work.token(), uploaded, type);
            committed = true;
            return ChatAttachmentResponse.from(result);
        } catch (IOException exception) {
            throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_UNAVAILABLE);
        } finally {
            try {
                if (work != null) {
                    // No-op after uploaded() committed; failed/cancelled leases cannot return to AVAILABLE.
                    states.uploadFailed(id, work.token());
                    if (!committed && uploaded != null) states.retainUncommittedObject(id, uploaded, false);
                }
            } finally {
                deleteTemporary(temporary);
                uploads.release();
            }
        }
    }

    @Override public Download download(UUID account, UUID id) {
        var attachment = states.view(account, id);
        if (attachment.getState() != ChatAttachmentState.AVAILABLE) throw ChatAttachmentStateService.conflict();
        if (!downloads.tryAcquire()) throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_QUOTA);
        try {
            InputStream input = storage.read(new ObjectRef(attachment.getObjectKey(), attachment.getObjectVersion()));
            return new Download(ChatAttachmentResponse.from(attachment), new FilterInputStream(input) {
                private boolean closed;
                @Override public void close() throws IOException {
                    if (closed) return;
                    closed = true;
                    try { super.close(); } finally { downloads.release(); }
                }
            });
        } catch (IOException exception) {
            downloads.release(); throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_UNAVAILABLE);
        }
    }

    static void deleteTemporary(Path path) {
        if (path != null) {
            try { Files.deleteIfExists(path); }
            catch (IOException exception) { path.toFile().deleteOnExit(); }
        }
    }
}
