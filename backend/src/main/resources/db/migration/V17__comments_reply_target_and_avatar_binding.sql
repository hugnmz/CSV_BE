-- ==============================================================================
-- FLYWAY MIGRATION V17: COMMENTS 3-LEVEL REPLY TARGET, AVATAR BINDING & SEARCH EXTENSIONS
-- Expand-only (tuân thủ Expand-and-Contract CI guard)
-- ==============================================================================

-- 1. Mở rộng bảng comments hỗ trợ tối đa 3 tầng (depth 0..2) & xác định rõ người được trả lời
ALTER TABLE comments
    ADD COLUMN IF NOT EXISTS depth SMALLINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS reply_to_comment_id UUID REFERENCES comments(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS reply_to_author_id UUID REFERENCES users(id) ON DELETE SET NULL;

-- 2. Mở rộng media_uploads để gắn kết avatar người dùng, bảo vệ khỏi UploadSessionReaper
-- Tái sử dụng purpose = 'LISTING' (bucket public, ClamAV scan) nên không sửa CHECK constraint của V14
ALTER TABLE media_uploads
    ADD COLUMN IF NOT EXISTS avatar_user_id UUID REFERENCES users(id) ON DELETE SET NULL;

-- 3. Extension phục vụ tìm kiếm người dùng tiếng Việt không dấu (PostgreSQL unaccent + pg_trgm)
CREATE EXTENSION IF NOT EXISTS unaccent;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Wrapper IMMUTABLE bắt buộc để tạo functional GIN index trên unaccent(lower(full_name))
CREATE OR REPLACE FUNCTION immutable_unaccent(text)
RETURNS text
LANGUAGE sql
IMMUTABLE
PARALLEL SAFE
STRICT
AS $$
    SELECT public.unaccent('public.unaccent', $1);
$$;
