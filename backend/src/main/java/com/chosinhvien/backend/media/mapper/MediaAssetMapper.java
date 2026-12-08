package com.chosinhvien.backend.media.mapper;

import com.chosinhvien.backend.media.dto.response.MediaAssetResponse;
import com.chosinhvien.backend.media.entity.MediaAsset;
import com.chosinhvien.backend.media.service.MediaUrlResolver;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.beans.factory.annotation.Autowired;

@Mapper(componentModel = "spring")
public abstract class MediaAssetMapper {

    @Autowired
    protected MediaUrlResolver mediaUrlResolver;

    @Mapping(target = "url", expression = "java(mediaUrlResolver.resolveUrl(mediaAsset.getObjectKey()))")
    @Mapping(target = "thumbnailUrl", expression = "java(mediaUrlResolver.resolveUrl(mediaAsset.getThumbnailObjectKey() != null ? mediaAsset.getThumbnailObjectKey() : mediaAsset.getObjectKey()))")
    public abstract MediaAssetResponse toResponse(MediaAsset mediaAsset);

}
