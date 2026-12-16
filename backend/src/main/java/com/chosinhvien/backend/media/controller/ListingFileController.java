package com.chosinhvien.backend.media.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.media.dto.response.PresignedDownloadUrlResponse;
import com.chosinhvien.backend.media.service.ListingFileDeliveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class ListingFileController {

    private final ListingFileDeliveryService listingFileDeliveryService;

    // Cấp Presigned GET URL ngắn hạn (Content-Disposition: attachment) để trình duyệt tải thẳng từ S3/MinIO
    @GetMapping("/api/v1/listings/{post}/media/{asset}/url")
    public ResponseEntity<ApiResponse<PresignedDownloadUrlResponse>> presignUrl(
            @PathVariable UUID post, @PathVariable UUID asset) {
        PresignedDownloadUrlResponse response =
                listingFileDeliveryService.presignDownload(listingFileDeliveryService.authorize(post, asset));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ResponseBuilder.ok(response).getBody());
    }
}
