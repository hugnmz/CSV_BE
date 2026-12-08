-- ==============================================================================
-- 🐘 FLYWAY MIGRATION V15: REMOVE SEEDED MARKET POST LISTINGS (FROM V4 & V5)
-- Xóa toàn bộ dữ liệu bài đăng mẫu (prefix f1000000-0000-0000-0000-*)
-- để người dùng test tạo bài đăng (listing) sạch từ đầu.
-- Giữ nguyên schools, categories, locations, roles, permissions và users.
-- ==============================================================================

-- 1. Xóa giao dịch phát sinh trên bài đăng mẫu (nếu có) do FK transactions.market_post_id dùng ON DELETE RESTRICT
DELETE FROM transactions
WHERE market_post_id::text LIKE 'f1000000-0000-0000-0000-%';

-- 2. Xóa báo cáo liên quan tới bài đăng mẫu (nếu có)
DELETE FROM reports
WHERE target_type = 'MARKET_POST'
  AND target_id::text LIKE 'f1000000-0000-0000-0000-%';

-- 3. Xóa toàn bộ bài đăng mẫu (tự động CASCADE sang textbook_market_post_details, market_post_media, comments
--    và SET NULL trên conversations.market_post_id, media_uploads.listing_id)
DELETE FROM market_posts
WHERE id::text LIKE 'f1000000-0000-0000-0000-%';
