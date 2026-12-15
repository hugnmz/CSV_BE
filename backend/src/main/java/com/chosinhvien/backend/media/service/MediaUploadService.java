package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.dto.response.MediaUploadStatusResponse;
import com.chosinhvien.backend.media.dto.response.UploadCredentialsResponse;

import java.util.List;
import java.util.UUID;

public interface MediaUploadService {

    MediaUploadStatusResponse init(UUID owner, InitMediaUploadRequest request);

    List<MediaUploadStatusResponse> initBatch(UUID owner, List<InitMediaUploadRequest> requests);

    UploadCredentialsResponse credentials(UUID owner, UUID upload);

    MediaUploadStatusResponse confirm(UUID owner, UUID upload);

    MediaUploadStatusResponse status(UUID owner, UUID upload);

    void cancel(UUID owner, UUID upload);
}
