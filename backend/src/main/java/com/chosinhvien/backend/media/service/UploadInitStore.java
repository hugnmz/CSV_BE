package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.entity.MediaUpload;

import java.util.UUID;

public interface UploadInitStore {

    MediaUpload initialize(UUID owner, InitMediaUploadRequest request);
}
