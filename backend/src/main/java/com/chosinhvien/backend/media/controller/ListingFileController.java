package com.chosinhvien.backend.media.controller;

import com.chosinhvien.backend.media.dto.response.DownloadResponse;
import com.chosinhvien.backend.media.dto.response.ReferenceResponse;
import com.chosinhvien.backend.media.service.ListingFileDeliveryService;
import lombok.RequiredArgsConstructor;
import com.chosinhvien.backend.media.service.ListingMediaLifecycleService;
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

    @GetMapping("/api/v1/listings/{post}/media/{asset}/content")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID post, @PathVariable UUID asset){

        // xác thực quyền xem có được mwor file ko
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
