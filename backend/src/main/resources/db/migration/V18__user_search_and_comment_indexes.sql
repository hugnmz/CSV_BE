-- ==============================================================================
-- FLYWAY MIGRATION V18: CONCURRENT INDEXES FOR USER SEARCH, LAZY COMMENTS & AVATAR BINDING
-- Yêu cầu V18__user_search_and_comment_indexes.sql.conf (executeInTransaction=false)
-- ==============================================================================

-- 1. Trigram GIN index cho tìm kiếm người dùng theo tên không dấu
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_users_fullname_trgm
    ON users USING gin (immutable_unaccent(lower(full_name)) gin_trgm_ops);

-- 2. Partial index cho lazy-load bình luận tầng 0 (parent_id IS NULL)
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_comments_post_root_created
    ON comments (market_post_id, created_at DESC)
    WHERE parent_id IS NULL;

-- 3. Partial index cho lazy-load bình luận con theo từng tầng (parent_id = :id)
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_comments_parent_created
    ON comments (parent_id, created_at ASC)
    WHERE parent_id IS NOT NULL;

-- 4. Partial index cho truy vấn avatar đang gắn của người dùng trên media_uploads
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_media_uploads_avatar_user
    ON media_uploads (avatar_user_id)
    WHERE avatar_user_id IS NOT NULL;
