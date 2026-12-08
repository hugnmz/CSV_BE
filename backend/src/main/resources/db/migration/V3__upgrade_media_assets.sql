-- ==============================================================================
-- 🐘 FLYWAY MIGRATION V3: UPGRADE MEDIA_ASSETS TABLE FOR ENTERPRISE PIPELINE
-- ==============================================================================

-- 1. Xóa cột url cũ (tính động runtime qua MediaUrlResolver)
ALTER TABLE media_assets DROP COLUMN IF EXISTS url;

-- 2. Thêm các cột metadata & lifecycle mới
ALTER TABLE media_assets
    ADD COLUMN IF NOT EXISTS uploaded_by UUID REFERENCES users(id) ON DELETE CASCADE,
    ADD COLUMN IF NOT EXISTS media_type VARCHAR(20) NOT NULL DEFAULT 'IMAGE',
    ADD COLUMN IF NOT EXISTS thumbnail_object_key VARCHAR(500),
    ADD COLUMN IF NOT EXISTS checksum VARCHAR(64),
    ADD COLUMN IF NOT EXISTS width INT,
    ADD COLUMN IF NOT EXISTS height INT,
    ADD COLUMN IF NOT EXISTS duration_ms BIGINT,
    ADD COLUMN IF NOT EXISTS status VARCHAR(30) NOT NULL DEFAULT 'READY',
    ADD COLUMN IF NOT EXISTS error_message VARCHAR(1000),
    ADD COLUMN IF NOT EXISTS expires_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS confirmed_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS processed_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

-- 3. Tạo index phục vụ scheduler dọn file rác (orphan cleanup)
CREATE INDEX IF NOT EXISTS idx_media_assets_cleanup 
    ON media_assets (status, expires_at) 
    WHERE status = 'PENDING_UPLOAD';

-- 4. Tạo index hỗ trợ tìm theo checksum (phục vụ deduplication)
CREATE INDEX IF NOT EXISTS idx_media_assets_checksum 
    ON media_assets (checksum) 
    WHERE checksum IS NOT NULL;
