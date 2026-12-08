package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;

import java.util.UUID;

public interface UploadAuthorization {

    UploadSession session(UUID owner, UUID id, boolean lock);

    MediaUpload upload(UUID owner, UUID id, boolean lock);
}
