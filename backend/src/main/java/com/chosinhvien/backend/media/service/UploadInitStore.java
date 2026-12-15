package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.entity.MediaUpload;

import java.util.List;
import java.util.UUID;

public interface UploadInitStore {

    MediaUpload initialize(UUID owner, InitMediaUploadRequest request);

    List<MediaUpload> initializeBatch(UUID owner, List<InitMediaUploadRequest> requests);
}
