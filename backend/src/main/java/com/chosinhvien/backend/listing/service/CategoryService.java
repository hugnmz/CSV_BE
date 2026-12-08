package com.chosinhvien.backend.listing.service;

import com.chosinhvien.backend.listing.dto.response.CategoryResponse;

import java.util.List;
import java.util.UUID;

public interface CategoryService {
    List<CategoryResponse> getAllCategory();

    List<UUID> getAllDesscendantIds(UUID parentId);
}
