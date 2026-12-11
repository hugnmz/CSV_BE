package com.chosinhvien.backend.listing.service.impl;

import com.chosinhvien.backend.auth.dto.response.UserProfileResponse;
import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.auth.mapper.UserMapper;
import com.chosinhvien.backend.auth.repository.SchoolRepository;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.utils.CursorUtil;
import com.chosinhvien.backend.common.utils.model.CursorData;
import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.listing.dto.response.SchoolResponse;
import com.chosinhvien.backend.listing.service.SchoolService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SchoolServiceImpl implements SchoolService {

    private final UserRepository userRepository;
    private final SchoolRepository schoolRepository;
    private final UserMapper userMapper;

    @Override
    @Transactional(readOnly = true)
    public List<SchoolResponse> getAllSchools() {
        return schoolRepository.findAll(Sort.by(Sort.Direction.ASC, "name")).stream()
                .map(s -> new SchoolResponse(s.getId(), s.getCode(), s.getName(), s.getLogoUrl()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CursorPageResponse<UserProfileResponse> findUserWithSchoolIds(
            UserPrincipal userPrincipal,
            String cursor,
            int limit
    ) {
        User currUser = userRepository.findById(userPrincipal.getId())
                .orElseThrow(() -> new NotFoundException("User", "userId", userPrincipal.getId()));

        if (currUser.getSchool() == null) {
            return CursorPageResponse.<UserProfileResponse>builder()
                    .content(Collections.emptyList())
                    .nextCursor(null)
                    .hasNext(false)
                    .pageSize(limit)
                    .build();
        }

        Pageable pageable = PageRequest.of(0, limit + 1);
        List<User> users;

        if (StringUtils.hasText(cursor)) {
            CursorData cursorData = CursorUtil.decodeCursor(cursor);
            if (cursorData != null && cursorData.getSortValue() != null && cursorData.getId() != null) {
                try {
                    Instant cursorCreatedAt = Instant.parse(cursorData.getSortValue());
                    users = userRepository.findPeersAfterCursor(
                            currUser.getSchool().getId(),
                            currUser.getId(),
                            cursorCreatedAt,
                            cursorData.getId(),
                            pageable
                    );
                } catch (Exception e) {
                    users = userRepository.findPeersInitial(currUser.getSchool().getId(), currUser.getId(), pageable);
                }
            } else {
                users = userRepository.findPeersInitial(currUser.getSchool().getId(), currUser.getId(), pageable);
            }
        } else {
            users = userRepository.findPeersInitial(currUser.getSchool().getId(), currUser.getId(), pageable);
        }

        // Tính toán hasNext và cắt danh sách đúng kích thước limit
        boolean hasNext = users.size() > limit;
        List<User> pageUsers = hasNext ? users.subList(0, limit) : users;

        // Sinh nextCursor từ bạn học cuối cùng trong trang
        String nextCursor = null;
        if (hasNext && !pageUsers.isEmpty()) {
            User lastUser = pageUsers.get(pageUsers.size() - 1);
            nextCursor = CursorUtil.encodeCursor(lastUser.getCreatedAt(), lastUser.getId());
        }

        List<UserProfileResponse> content = pageUsers.stream()
                .map(userMapper::toUserProfile)
                .collect(Collectors.toList());

        return CursorPageResponse.<UserProfileResponse>builder()
                .content(content)
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .pageSize(limit)
                .build();
    }
}
