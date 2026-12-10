package com.chosinhvien.backend.listing.service.impl;

import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.MultiMatchQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.TermQuery;
import co.elastic.clients.json.JsonData;
import com.chosinhvien.backend.auth.entity.School;
import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.auth.repository.SchoolRepository;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.BadRequestException;
import com.chosinhvien.backend.common.exception.InputValidationException;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.common.exception.UnauthorizedException;
import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.utils.BotFilterUtil;
import com.chosinhvien.backend.common.utils.CursorUtil;
import com.chosinhvien.backend.common.utils.model.CursorData;
import com.chosinhvien.backend.common.utils.HtmlSanitizerUtil;
import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.document.MarketPostDocument;
import com.chosinhvien.backend.listing.dto.request.*;
import com.chosinhvien.backend.listing.dto.response.CommentResponse;
import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.listing.dto.response.MarketPostDetailResponse;
import com.chosinhvien.backend.listing.dto.response.MarketPostSummaryResponse;
import com.chosinhvien.backend.listing.entity.*;
import com.chosinhvien.backend.listing.service.CategoryService;
import com.chosinhvien.backend.media.common.MediaStatus;
import com.chosinhvien.backend.media.entity.MediaAsset;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.service.ListingMediaLifecycleService;
import com.chosinhvien.backend.media.service.MediaListingBindingService;
import org.springframework.beans.factory.ObjectProvider;
import com.chosinhvien.backend.listing.mapper.ListingMapper;
import com.chosinhvien.backend.listing.repository.*;
import com.chosinhvien.backend.listing.service.ElasticsearchSyncService;
import com.chosinhvien.backend.listing.service.ListingService;
import com.chosinhvien.backend.listing.service.RedisViewCountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.client.elc.NativeQueryBuilder;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.query_dsl.TermsQuery;
import java.util.ArrayList;

import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class ListingServiceImpl implements ListingService {

    private final HtmlSanitizerUtil htmlSanitizerUtil;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final SchoolRepository schoolRepository;
    private final LocationRepository locationRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final MarketPostRepository marketPostRepository;
    private final ListingMapper listingMapper;
    private final RedisViewCountService redisViewCountService;
    private final ElasticsearchSyncService elasticsearchSyncService;
    private final ElasticsearchOperations elasticsearchOperations;
    private final CommentRepository commentRepository;
    private final CategoryService categoryService;
    private final ObjectProvider<MediaListingBindingService> mediaListingBindingServiceProvider;
    private final ObjectProvider<ListingMediaLifecycleService> listingMediaLifecycleServiceProvider;


    @Override
    @Transactional
    public MarketPostDetailResponse createListing(CreateMarketPostRequest request, UserPrincipal currUser) {

        // 1. Kiểm tra category
        Category category = categoryRepository.findCategoryById(request.getCategoryId())
                .orElseThrow(() -> new NotFoundException("Category", "categoryId", request.getCategoryId()));

        // 2. BR-06: Giáo trình bắt buộc phải có courseCode
        if (Boolean.TRUE.equals(category.getIsTextbook())) {
            if (request.getTextbookDetail() == null ||
                    !StringUtils.hasText(request.getTextbookDetail().getCourseCode())) {
                throw new InputValidationException("courseCode", "Danh mục Giáo trình bắt buộc phải nhập mã môn học (BR-06)");
            }
        }

        // 3. Load người bán
        User user = userRepository.findById(currUser.getId())
                .orElseThrow(() -> new NotFoundException("User", "id", currUser.getId()));

        UUID schoolId = request.getSchoolId() != null ? request.getSchoolId() : schoolRepository.findSchoolIdByUserId(currUser.getId());

        // 4. Load school
        School school = schoolRepository.findById(schoolId)
                .orElseThrow(() -> new NotFoundException("School", "id", request.getSchoolId()));

        // 5. Load location (optional)
        Location location = null;
        if (request.getLocationId() != null) {
            location = locationRepository.findById(request.getLocationId())
                    .orElseThrow(() -> new NotFoundException("Location", "id", request.getLocationId()));
        }

        // 6. BR-14: Sanitize chống XSS
        String cleanTitle = HtmlSanitizerUtil.sanitize(request.getTitle());
        String cleanDescription = HtmlSanitizerUtil.sanitize(request.getDescription());

        // 7. Khởi tạo MarketPost
        MarketPost marketPost = MarketPost.builder()
                .title(cleanTitle)
                .description(cleanDescription)
                .price(request.getPrice())
                .status(MarketPostStatus.ACTIVE)
                .seller(user)
                .school(school)
                .category(category)
                .location(location)
                .viewCount(0L)
                .version(0L)
                .build();

        // 8. Gán thông tin giáo trình nếu có
        if (request.getTextbookDetail() != null && StringUtils.hasText(request.getTextbookDetail().getCourseCode())) {
            TextbookMarketPostDetail detail = TextbookMarketPostDetail.builder()
                    .marketPost(marketPost)
                    .courseCode(request.getTextbookDetail().getCourseCode().trim().toUpperCase())
                    .lecturerName(HtmlSanitizerUtil.sanitize(request.getTextbookDetail().getLecturerName()))
                    .edition(HtmlSanitizerUtil.sanitize(request.getTextbookDetail().getEdition()))
                    .build();
            marketPost.setTextbookDetail(detail);
        }

        // 9. Gán media (tối đa 5 ảnh/video/file)
        MediaListingBindingService bindingService = mediaListingBindingServiceProvider.getIfAvailable();
        MarketPost savedPost;
        if (bindingService != null) {
            // Pipeline media mới: lưu bài đăng trước để có postId rồi khóa SESSION -> UPLOAD và gắn media
            savedPost = marketPostRepository.saveAndFlush(marketPost);
            List<UUID> requestedIds = request.getMediaAssetIds() != null ? request.getMediaAssetIds() : List.of();
            bindingService.replace(savedPost, currUser.getId(), requestedIds);
            savedPost = marketPostRepository.save(savedPost);
        } else {
            // Luồng MVP cũ khi app.media.enabled=false
            if (request.getMediaAssetIds() != null && !request.getMediaAssetIds().isEmpty()) {
                if (request.getMediaAssetIds().size() > 5) {
                    throw new BadRequestException("Tối đa 5 ảnh cho mỗi tin đăng");
                }
                List<MediaAsset> assets = mediaAssetRepository.findAllByIdIn(request.getMediaAssetIds());
                if (assets.size() != request.getMediaAssetIds().size()) {
                    throw new BadRequestException("Một hoặc nhiều media asset không tồn tại");
                }
                // BR: Phải là trạng thái READY và chính chủ upload
                for (MediaAsset asset : assets) {
                    if (asset.getStatus() != MediaStatus.READY) {
                        throw new BadRequestException("Media '" + asset.getOriginalName() + "' chưa hoàn tất upload");
                    }
                    if (!asset.getUploadedBy().getId().equals(currUser.getId())) {
                        throw new UnauthorizedException("Bạn không có quyền sử dụng media của người dùng khác");
                    }
                }

                Map<UUID, MediaAsset> assetMap = assets.stream().collect(Collectors.toMap(MediaAsset::getId, a -> a));
                Set<MarketPostMedia> mediaSet = new HashSet<>();
                for (int i = 0; i < request.getMediaAssetIds().size(); i++) {
                    UUID mediaId = request.getMediaAssetIds().get(i);
                    mediaSet.add(MarketPostMedia.builder()
                            .id(new MarketPostMediaId())
                            .marketPost(marketPost)
                            .mediaAsset(assetMap.get(mediaId))
                            .sortOrder(i)
                            .build());
                }
                marketPost.setMediaList(mediaSet);
            }
            savedPost = marketPostRepository.save(marketPost);
        }

        // 10. Sync ES bất đồng bộ sau khi lưu PostgreSQL
        elasticsearchSyncService.indexPost(savedPost);
        return listingMapper.toDetailResponse(savedPost);
    }


    @Override
    @Transactional(readOnly = true)
    public PageResponse<MarketPostSummaryResponse> getSellerListings(UUID sellerId, int page, int size) {
        if (!userRepository.existsById(sellerId)) {
            throw new NotFoundException("User", "sellerId", sellerId);
        }
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<MarketPost> postPage = marketPostRepository.findBySeller_IdAndStatus(
                sellerId, MarketPostStatus.ACTIVE, pageable);

        List<MarketPostSummaryResponse> items = postPage.getContent().stream()
                .map(listingMapper::toSummaryResponse)
                .collect(Collectors.toList());

        // Batch load commentCount — 1 query duy nhất, không N+1
        if (!items.isEmpty()) {
            List<UUID> postIds = postPage.getContent().stream()
                    .map(p -> p.getId())
                    .collect(Collectors.toList());
            Map<UUID, Long> commentCounts = commentRepository
                    .countByMarketPostIdsAndIsDeletedFalse(postIds)
                    .stream()
                    .collect(Collectors.toMap(
                            row -> (UUID) row[0],
                            row -> (Long) row[1]
                    ));
            items.forEach(dto -> dto.setCommentCount(commentCounts.getOrDefault(dto.getId(), 0L)));
        }

        return PageResponse.of(postPage.map(p -> items.get(postPage.getContent().indexOf(p))));
    }


    @Override
    @Transactional(readOnly = true)
    public MarketPostDetailResponse getListingDetail(UUID id, UserPrincipal currUser, String clientIp, String userAgent) {

        MarketPost post = marketPostRepository.findDetailById(id)
                .orElseThrow(() -> new NotFoundException("MarketPost", "id", id));

        if (post.getStatus() == MarketPostStatus.HIDDEN || post.getStatus() == MarketPostStatus.DELETED) {
            throw new NotFoundException("Tin đăng không còn khả dụng hoặc đã bị gỡ");
        }

        // BUG FIX: !isBot() mới tăng lượt xem — người thật mới được tính
        if (!BotFilterUtil.isBot(userAgent)) {
            UUID userId = currUser != null ? currUser.getId() : null;
            redisViewCountService.incrementViewCountIfAllowed(id, userId, clientIp, userAgent);
        }

        long pendingViews = redisViewCountService.getPendingViews(id);
        MarketPostDetailResponse response = listingMapper.toDetailResponse(post);
        // Hiển thị view count thời gian thực = DB + Redis pending
        response.setViewCount(post.getViewCount() + pendingViews);
        return response;
    }


    @Override
    @Transactional
    public MarketPostDetailResponse updateListing(UUID id, UpdateMarketPostRequest request, UserPrincipal currentUser) {

        MediaListingBindingService bindingService = mediaListingBindingServiceProvider.getIfAvailable();
        // Khóa bài đăng trước SESSION -> UPLOAD khi pipeline media mới đang bật để đảm bảo thứ tự khóa
        MarketPost post = (bindingService != null
                ? marketPostRepository.lockForMedia(id)
                : marketPostRepository.findById(id))
                .orElseThrow(() -> new NotFoundException("MarketPost", "id", id));

        // BR-07: Kiểm tra quyền sở hữu (dùng seller.id chứ không phải post.id)
        if (!post.getSeller().getId().equals(currentUser.getId())) {
            throw new UnauthorizedException("Bạn không có quyền chỉnh sửa tin đăng này (BR-07)");
        }

        if (post.getStatus() == MarketPostStatus.DELETED || post.getStatus() == MarketPostStatus.SOLD) {
            throw new BadRequestException("Không thể chỉnh sửa tin đăng đã bán hoặc đã xóa");
        }

        // BR-08: Optimistic Locking
        if (!Objects.equals(request.getVersion(), post.getVersion())) {
            throw new BadRequestException("Tin đăng vừa được cập nhật bởi thao tác khác, vui lòng tải lại trang (BR-08)");
        }

        // BR-14: Sanitize
        post.setTitle(HtmlSanitizerUtil.sanitize(request.getTitle()));
        post.setDescription(HtmlSanitizerUtil.sanitize(request.getDescription()));
        post.setPrice(request.getPrice());

        if (request.getLocationId() != null) {
            Location location = locationRepository.findById(request.getLocationId())
                    .orElseThrow(() -> new NotFoundException("Location", "id", request.getLocationId()));
            post.setLocation(location);
        }

        if (Boolean.TRUE.equals(post.getCategory().getIsTextbook()) && request.getTextbookDetail() != null) {
            if (post.getTextbookDetail() != null) {
                post.getTextbookDetail().setCourseCode(request.getTextbookDetail().getCourseCode());
                post.getTextbookDetail().setLecturerName(HtmlSanitizerUtil.sanitize(request.getTextbookDetail().getLecturerName()));
                post.getTextbookDetail().setEdition(HtmlSanitizerUtil.sanitize(request.getTextbookDetail().getEdition()));
            }
        }

        // Cập nhật danh sách và thứ tự media nếu client gửi lên khi pipeline media mới đang bật
        if (bindingService != null && request.getMediaAssetIds() != null) {
            bindingService.replace(post, currentUser.getId(), request.getMediaAssetIds());
        }

        MarketPost updated = marketPostRepository.save(post);
        // Sync ES sau khi update
        elasticsearchSyncService.indexPost(updated);
        return listingMapper.toDetailResponse(updated);
    }


    @Override
    @Transactional
    public void deleteListing(UUID id, UserPrincipal currentUser) {
        // Khi pipeline media mới bật, dùng ListingMediaLifecycleService để chặn xóa bài có giao dịch và dọn media
        ListingMediaLifecycleService lifecycleService = listingMediaLifecycleServiceProvider.getIfAvailable();
        if (lifecycleService != null) {
            lifecycleService.delete(id, currentUser);
            return;
        }

        MarketPost post = marketPostRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("MarketPost", "id", id));

        boolean isAdmin = currentUser.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        if (!post.getSeller().getId().equals(currentUser.getId()) && !isAdmin) {
            throw new UnauthorizedException("Bạn không có quyền xóa tin đăng này (BR-07)");
        }

        // BR-05: Soft Delete — chuyển sang HIDDEN
        post.setStatus(MarketPostStatus.HIDDEN);
        MarketPost saved = marketPostRepository.save(post);

        // BUG FIX: Sync status HIDDEN sang ES để bài không còn hiện trên search
        elasticsearchSyncService.indexPost(saved);
    }


    @Override
    @Transactional
    public MarketPostDetailResponse markAsSold(UUID id, MarkSoldRequest request, UserPrincipal currentUser) {

        MarketPost post = marketPostRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("MarketPost", "id", id));

        if (!post.getSeller().getId().equals(currentUser.getId())) {
            throw new UnauthorizedException("Bạn không phải chủ sở hữu tin đăng này (BR-07)");
        }

        if (!post.getStatus().equals(MarketPostStatus.ACTIVE)) {
            throw new BadRequestException("Chỉ tin đăng đang ở trạng thái 'Đang bán' mới được đánh dấu đã bán");
        }

        // BR-08: Optimistic Locking
        if (!Objects.equals(request.getVersion(), post.getVersion())) {
            throw new BadRequestException("Trạng thái tin đăng đã thay đổi, vui lòng tải lại trang (BR-08)");
        }

        post.setStatus(MarketPostStatus.SOLD);
        MarketPost saved = marketPostRepository.save(post);

        // BUG FIX: Sync status SOLD sang ES để bài không còn hiện trên search
        elasticsearchSyncService.indexPost(saved);
        return listingMapper.toDetailResponse(saved);
    }


    @Override
    @Transactional(readOnly = true)
    public CursorPageResponse<MarketPostSummaryResponse> searchAndFilterListings(MarketPostFilterRequest filter) {

        // ── 1. Chuẩn hóa tham số phân trang ──────────────────────────────────
        int limit = (filter.getLimit() != null && filter.getLimit() > 0)
                ? Math.min(filter.getLimit(), 100)
                : 20;

        // Validate khoảng giá
        if (filter.getMinPrice() != null && filter.getMaxPrice() != null
                && filter.getMinPrice().compareTo(filter.getMaxPrice()) > 0) {
            throw new BadRequestException("minPrice không được lớn hơn maxPrice");
        }

        // ── 2. Xây dựng Elasticsearch BoolQuery ───────────────────────────────
        BoolQuery.Builder boolQuery = new BoolQuery.Builder();

        // Luôn filter status = ACTIVE (không được thấy bài HIDDEN/SOLD/DELETED)
        boolQuery.filter(TermQuery.of(t -> t.field("status").value("ACTIVE"))._toQuery());

        // Full-text search Tiếng Việt với vi_analyzer + Fuzzy typo tolerance
        if (StringUtils.hasText(filter.getKeyword())) {
            boolQuery.must(MultiMatchQuery.of(m -> m
                    .query(filter.getKeyword().trim())
                    .fields("title^3", "description^1")  // title quan trọng hơn description 3x
                    .fuzziness("AUTO")                    // Tự động xử lý typo 1-2 ký tự
            )._toQuery());
        }

        if(filter.getCategoryId() != null){

            List<UUID> targetCategoryIds = new ArrayList<>();

            targetCategoryIds.add(filter.getCategoryId());

            List<UUID> descendantIds = categoryService.getAllDesscendantIds(filter.getCategoryId());

            if( descendantIds != null && !descendantIds.isEmpty()){
                targetCategoryIds.addAll(descendantIds);
            }

            List<FieldValue> categoryFieldValues = targetCategoryIds.stream()
                    .map(id -> FieldValue.of(id.toString()))
                    .toList();


            // Filter theo categoryId (exact match)
            boolQuery.filter(TermsQuery.of(t -> t
                    .field("categoryId")
                    .terms(v -> v.value(categoryFieldValues))
            )._toQuery());
        }


        // Filter theo schoolId
        if (filter.getSchoolId() != null) {
            boolQuery.filter(TermQuery.of(t -> t
                    .field("schoolId")
                    .value(filter.getSchoolId().toString()))._toQuery());
        }

        // Filter theo locationId
        if (filter.getLocationId() != null) {
            boolQuery.filter(TermQuery.of(t -> t
                    .field("locationId")
                    .value(filter.getLocationId().toString()))._toQuery());
        }

        // Filter theo courseCode (giáo trình)
        if (StringUtils.hasText(filter.getCourseCode())) {
            boolQuery.filter(TermQuery.of(t -> t
                    .field("courseCode")
                    .value(filter.getCourseCode().trim().toUpperCase()))._toQuery());
        }

        // Filter theo khoảng giá
        if (filter.getMinPrice() != null || filter.getMaxPrice() != null) {
            final var minPrice = filter.getMinPrice();
            final var maxPrice = filter.getMaxPrice();
            boolQuery.filter(co.elastic.clients.elasticsearch._types.query_dsl.Query.of(q -> q
                    .range(r -> r
                            .untyped(u -> {
                                u.field("price");
                                if (minPrice != null) u.gte(JsonData.of(minPrice));
                                if (maxPrice != null) u.lte(JsonData.of(maxPrice));
                                return u;
                            })
                    )
            ));
        }

        // ── 3. Cursor-based Search After (Infinite Scroll) ────────────────────
        // Lấy limit + 1 để biết còn trang tiếp theo không
        NativeQueryBuilder queryBuilder = NativeQuery.builder()
                .withQuery(boolQuery.build()._toQuery())
                .withSort(s -> s
                        .field(f -> f.field("createdAt").order(SortOrder.Desc)))
                .withSort(s -> s
                        .field(f -> f.field("id.keyword").order(SortOrder.Desc))) // tie-breaker keyword field
                .withMaxResults(limit + 1);

        // Decode cursor và áp dụng search_after nếu không phải trang đầu
        if (StringUtils.hasText(filter.getCursor())) {
            CursorData cursorData = CursorUtil.decodeCursor(filter.getCursor());
            if (cursorData != null && cursorData.getSortValue() != null && cursorData.getId() != null) {
                // search_after nhận mảng các giá trị sort để tiếp tục từ vị trí cursor
                queryBuilder.withSearchAfter(List.of(cursorData.getSortValue(), cursorData.getId().toString()));
            }
        }

        // ── 4. Thực thi query ─────────────────────────────────────────────────
        NativeQuery nativeQuery = queryBuilder.build();
        SearchHits<MarketPostDocument> searchHits = elasticsearchOperations.search(
                nativeQuery, MarketPostDocument.class);

        List<MarketPostDocument> documents = searchHits.getSearchHits().stream()
                .map(SearchHit::getContent)
                .collect(Collectors.toList());

        // ── 5. Xử lý phân trang Cursor ────────────────────────────────────────
        boolean hasNext = documents.size() > limit;
        List<MarketPostDocument> pageDocuments = hasNext
                ? documents.subList(0, limit)
                : documents;

        // Tạo nextCursor từ bài cuối cùng trong trang hiện tại
        String nextCursor = null;
        if (hasNext && !pageDocuments.isEmpty()) {
            MarketPostDocument lastDoc = pageDocuments.get(pageDocuments.size() - 1);
            nextCursor = CursorUtil.encodeCursor(
                    lastDoc.getCreatedAt(),          // sortValue = ISO timestamp
                    UUID.fromString(lastDoc.getId()) // tie-breaker UUID
            );
        }

        // ── 6. Map Document → DTO và trả về ──────────────────────────────────
        List<MarketPostSummaryResponse> items = listingMapper.toSummaryFromDocumentList(pageDocuments);

        return CursorPageResponse.<MarketPostSummaryResponse>builder()
                .content(items)
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .pageSize(items.size())
                .build();
    }

    @Override
    @Transactional
    public CommentResponse createComment(UUID id, CreateCommentRequest request, UserPrincipal currentUser) {

        MarketPost post = marketPostRepository.findById(id).orElseThrow(
                () -> new NotFoundException("MarketPost", "id", id)
        );

        User user = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new NotFoundException("User", "id", currentUser.getId()));


        Comment parent = null;
        if(request.getParentId() != null) {
            parent = commentRepository.findById(request.getParentId()).orElseThrow(
                    () -> new NotFoundException("Comment", "id", request.getParentId()));

            if(!parent.getMarketPost().getId().equals(id)){
                throw new BadRequestException("Bình luận cha không thuộc tin đăng này");
            }
        }

        Comment comment = Comment.builder()
                .marketPost(post)
                .author(user)
                .content(HtmlSanitizerUtil.sanitize(request.getContent()))
                .parent(parent)
                .isDeleted(false)
                .build();
        Comment savedComment = commentRepository.save(comment);
        return listingMapper.toCommentResponse(savedComment);
    }

    @Override
    public PageResponse<CommentResponse> getComments(UUID listingId, int page, int size) {

        if (!marketPostRepository.existsById(listingId)) {
            throw new NotFoundException("MarketPost", "id", listingId);
        }


        Pageable pageable = PageRequest.of(page, size);

        Page<Comment> comments = commentRepository.findByMarketPost_IdAndIsDeletedFalseOrderByCreatedAtDesc(listingId, pageable);

        List<CommentResponse> items =
                comments.getContent().stream().map(
                        listingMapper::toCommentResponse
                ).toList();
        return PageResponse.<CommentResponse>builder()
                .items(items)
                .page(comments.getNumber())
                .size(comments.getSize())
                .totalItems(comments.getTotalElements())
                .totalPages(comments.getTotalPages())
                .hasNext(comments.isLast())
                .build();

    }
}
