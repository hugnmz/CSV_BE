package com.chosinhvien.backend.listing.mapper;

import com.chosinhvien.backend.listing.dto.response.CategoryResponse;
import com.chosinhvien.backend.listing.entity.Category;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface CategoryMapper {
    CategoryResponse toCategoryResponse(Category category);
}
