package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.model.ClaimedJob;
import com.chosinhvien.backend.media.model.PublishedObject;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MediaJobLeaseService {

    Optional<ClaimedJob> claim(UUID jobId);

    boolean renewLease(UUID jobId, UUID leaseToken);

    UUID registerCandidate(
            UUID uploadId,
            String bucket,
            String key,
            ObjectRole role,
            UUID attemptToken,
            RenderedArtifact artifact
    );

    boolean commitReady(UUID jobId, UUID leaseToken, List<PublishedObject> published);

    void scheduleRetry(UUID jobId, UUID leaseToken, String errorCode);

    void failPermanent(UUID jobId, UUID leaseToken, String errorCode, boolean policyRejected);
}
