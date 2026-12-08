package com.chosinhvien.backend.listing.service.impl;

import com.chosinhvien.backend.listing.dto.response.CategoryResponse;
import com.chosinhvien.backend.listing.entity.Category;
import com.chosinhvien.backend.listing.mapper.ListingMapper;
import com.chosinhvien.backend.listing.repository.CategoryRepository;
import com.chosinhvien.backend.listing.service.CategoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final ListingMapper listingMapper;

    @Override
    public List<CategoryResponse> getAllCategory() {

        List<Category> categories = categoryRepository.findAll();

        List<CategoryResponse> responses = categories.stream().map(
                listingMapper::toCategoryResponse
        ).toList();

        return responses;
    }

    @Override
    public List<UUID> getAllDesscendantIds(UUID parentId) {
        if (parentId == null) {
            return Collections.emptyList();
        }

        List<Category> categories = categoryRepository.findAll();

        Map<UUID, List<UUID>> childrenMap = categories.stream()
                .filter(c -> c.getParent() != null)
                .collect(Collectors.groupingBy(
                        c -> c.getParent().getId(),
                        Collectors.mapping(Category::getId, Collectors.toList())
                ));

        List<UUID> descendantIds = new ArrayList<>();
        Queue<UUID> queue = new LinkedList<>();

        List<UUID> directChildren = childrenMap.get(parentId);
        if (directChildren != null) {
            queue.addAll(directChildren);
        }

        while (!queue.isEmpty()) {
            UUID currId = queue.poll();
            descendantIds.add(currId);

            List<UUID> nextChild = childrenMap.get(currId);
            if (nextChild != null && !nextChild.isEmpty()) {
                queue.addAll(nextChild);
            }
        }

        return descendantIds;
    }
}
