package com.chosinhvien.backend.media.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.dto.request.VisibilityRequest;
import com.chosinhvien.backend.media.service.ListingMediaLifecycleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import lombok.RequiredArgsConstructor;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/listings")
@PreAuthorize("isAuthenticated()")
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class ListingVisibilityController {

    private final ListingMediaLifecycleService listingMediaLifecycleService;

    @PatchMapping("/{id}/visibility")
    public ResponseEntity<ApiResponse<Void>> visibility(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody VisibilityRequest visibilityRequest) {
        listingMediaLifecycleService.visibility(id, user, visibilityRequest);
        return ResponseBuilder.ok(null);
    }
}
