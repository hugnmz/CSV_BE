package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.common.exception.ForbiddenException;
import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.UploadAuthorization;

import java.util.UUID;


import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import lombok.RequiredArgsConstructor;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/** Không lộ session/media ID của tài khoản khác; chat kiểm tra membership ở mỗi request. */
@Service
@RequiredArgsConstructor
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class UploadAuthorizationImpl implements UploadAuthorization {

    private final UploadSessionRepository uploadSessionRepository;
    private final MediaUploadRepository mediaUploadRepository;
    private final ConversationAccessService conversations;

    // kiểm tra quyền trên phiên upload
    @Override
    public UploadSession session(UUID owner, UUID id, boolean lock) {

        UploadSession uploadSession = (lock ? uploadSessionRepository.lock(id) : uploadSessionRepository.findById(id))
                .orElseThrow(() ->
                        new ForbiddenException(
                                "Không có quyền truy cập phiên upload"));

        // kiểm tra đúng người đó k
        if(!owner.equals(uploadSession.getOwnerId())) throw new ForbiddenException("Không có quyền truy cập phiên upload");

        // nếu là upload file ở chat thì cần 2 lớp ktra
        // user có quyền chat ko và user có thuộc đoạn chat đó ko
        if(UploadPurpose.CHAT.equals(uploadSession.getPurpose())){
            Authentication authen = SecurityContextHolder.getContext().getAuthentication();

            if(authen == null || authen.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("CHAT_SEND")))
                throw new ForbiddenException("Không có quyền gửi file chat");

            conversations.requireMember(owner, uploadSession.getConversationId(), false);
        }

        return uploadSession;
    }

    // kiemr tra quyền trên từng file upload
    @Override
    public MediaUpload upload(UUID owner, UUID id, boolean lock) {
        MediaUpload media = mediaUploadRepository.findById(id).orElseThrow(() -> new ForbiddenException("Không có quyền truy cập media"));
        session(owner, media.getSessionId(), lock);

        MediaUpload m = lock ? mediaUploadRepository.lock(id).orElseThrow() : media;
        if(!m.getOwnerId().equals(owner)){
            throw new ForbiddenException("Không có quyền truy cập media");
        }

        return m;
    }
}
