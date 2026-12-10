package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.common.exception.BaseBusinessException;
import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import com.chosinhvien.backend.messaging.dto.request.ChatAttachmentCreateRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatAttachmentResponse;
import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import com.chosinhvien.backend.messaging.service.ChatAttachmentService;
import com.chosinhvien.backend.messaging.service.ChatAttachmentStorage;
import com.chosinhvien.backend.messaging.service.model.AttachmentDownload;
import com.chosinhvien.backend.messaging.service.model.AttachmentWork;
import com.chosinhvien.backend.messaging.service.model.StorageObjectRef;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ChatAttachmentServiceImpl implements ChatAttachmentService {

    private final ChatAttachmentStateService states;
    private final ChatAttachmentStorage storage;
    private final Semaphore uploads = new Semaphore(4);
    private final Semaphore downloads = new Semaphore(8);

    @Override
    public ChatAttachmentResponse create(UUID account, UUID conversation, ChatAttachmentCreateRequest request) {
        return ChatAttachmentResponse.from(states.create(account, conversation, request));
    }

    @Override
    public ChatAttachmentResponse get(UUID account, UUID id) {
        return ChatAttachmentResponse.from(states.view(account, id));
    }

    @Override
    public ChatAttachmentResponse cancel(UUID account, UUID id) {
        return ChatAttachmentResponse.from(states.cancel(account, id));
    }

    @Override
    public ChatAttachmentResponse upload(UUID account, UUID id, InputStream content) {
        if (!uploads.tryAcquire()) {
            throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_QUOTA);
        }

        Path temporary = null;
        AttachmentWork work = null;
        StorageObjectRef uploaded = null;
        boolean committed = false;

        try {
            work = states.beginUpload(account, id);
            temporary = Files.createTempFile("csv-chat-upload-", ".bin");

            ChatAttachment attachment = work.attachment();
            ChatAttachmentContent.spool(content, temporary, attachment.getSizeBytes(), attachment.getSha256());
            String type = ChatAttachmentContent.contentType(temporary, attachment.getDeclaredType());

            uploaded = new StorageObjectRef(attachment.getObjectKey(), null);
            uploaded = storage.write(attachment.getObjectKey(), temporary);

            ChatAttachment result = states.uploaded(id, work.token(), uploaded, type);
            committed = true;

            return ChatAttachmentResponse.from(result);
        } catch (IOException exception) {
            throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_UNAVAILABLE);
        } finally {
            try {
                if (work != null) {
                    states.uploadFailed(id, work.token());
                    if (!committed && uploaded != null) {
                        states.retainUncommittedObject(id, uploaded, false);
                    }
                }
            } finally {
                deleteTemporary(temporary);
                uploads.release();
            }
        }
    }

    @Override
    public AttachmentDownload download(UUID account, UUID id) {
        ChatAttachment attachment = states.view(account, id);
        if (attachment.getState() != ChatAttachmentState.AVAILABLE) {
            throw ChatAttachmentStateService.conflict();
        }

        if (!downloads.tryAcquire()) {
            throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_QUOTA);
        }

        try {
            InputStream input = storage.read(
                    new StorageObjectRef(attachment.getObjectKey(), attachment.getObjectVersion())
            );

            return new AttachmentDownload(
                    ChatAttachmentResponse.from(attachment),
                    new FilterInputStream(input) {
                        private boolean closed;

                        @Override
                        public void close() throws IOException {
                            if (closed) {
                                return;
                            }
                            closed = true;
                            try {
                                super.close();
                            } finally {
                                downloads.release();
                            }
                        }
                    }
            );
        } catch (IOException exception) {
            downloads.release();
            throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_UNAVAILABLE);
        }
    }

    static void deleteTemporary(Path path) {
        if (path == null) {
            return;
        }

        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            path.toFile().deleteOnExit();
        }
    }
}
