package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.dto.request.VisibilityRequest;

import java.util.UUID;

public interface ListingMediaLifecycleService {

    void delete(UUID id, UserPrincipal u);
    void visibility(UUID id, UserPrincipal u, VisibilityRequest visibilityRequest);
    boolean purgeExpired(UUID id);

}

