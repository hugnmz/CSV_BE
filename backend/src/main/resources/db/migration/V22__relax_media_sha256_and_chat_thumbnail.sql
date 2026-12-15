-- V22: Cho phép bỏ tính SHA-256 trên client (nullable source_sha256 / sha256)
-- và bổ sung cột thumbnail_object_key cho video/ảnh chat (Expand-and-Contract safe).

ALTER TABLE media_uploads
    ALTER COLUMN source_sha256 DROP NOT NULL;

ALTER TABLE chat_attachments
    ALTER COLUMN sha256 DROP NOT NULL;

ALTER TABLE chat_attachments
    ADD COLUMN IF NOT EXISTS thumbnail_object_key VARCHAR(500);
