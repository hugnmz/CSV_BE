package com.chosinhvien.backend.media.dto.response;

import java.util.List;

public record MultipartStatusResponse(boolean completed, List<UploadedPart> parts) {}