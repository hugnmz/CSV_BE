package com.chosinhvien.backend.listing.repository;

import com.chosinhvien.backend.listing.entity.Category;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CategoryRepository extends JpaRepository<Category, UUID> {
    Optional<Category> findCategoryById(UUID id);

    @Cacheable
    List<Category> findAll();
}
