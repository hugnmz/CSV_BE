package com.chosinhvien.backend.media.repository;

import com.chosinhvien.backend.media.common.MediaStatus;
import com.chosinhvien.backend.media.entity.MediaAsset;
import jakarta.validation.constraints.Size;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MediaAssetRepository extends JpaRepository<MediaAsset, UUID> {

    List<MediaAsset> findAllByIdIn(@Size(max = 15, message = "Tối đa 15 tệp media cho mỗi tin đăng") List<UUID> mediaAssetIds);
}
