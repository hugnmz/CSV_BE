package com.chosinhvien.backend.media.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.media.dto.response.DownloadResponse;
import com.chosinhvien.backend.media.dto.response.PresignedDownloadUrlResponse;
import com.chosinhvien.backend.media.service.ListingFileDeliveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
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

    // Giữ tương thích ngược cho client cũ đang tải trực tiếp qua stream Backend
    @GetMapping("/api/v1/listings/{post}/media/{asset}/content")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID post, @PathVariable UUID asset) {
        DownloadResponse d = listingFileDeliveryService.open(listingFileDeliveryService.authorize(post, asset));

        return ResponseEntity.ok().cacheControl(CacheControl.noCache())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(d.filename(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(d.size())
                .body(new InputStreamResource(d.content()));
    }
}
