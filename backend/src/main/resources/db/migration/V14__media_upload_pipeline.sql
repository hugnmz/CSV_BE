-- V14: Hệ thống upload, kiểm dịch, xử lý media/file thống nhất cho Bài đăng & Chat
-- Tuân thủ đặc tả kỹ thuật v1.1: direct upload vào quarantine -> transactional outbox -> RabbitMQ -> worker.

-- 1. Bổ sung cột quản lý ẩn bài đăng (giữ 30 ngày trước khi tự động xóa vĩnh viễn nếu không có giao dịch)
ALTER TABLE market_posts
    ADD COLUMN IF NOT EXISTS hidden_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS hidden_from_status VARCHAR(20);

CREATE INDEX IF NOT EXISTS idx_market_posts_hidden_purge
    ON market_posts (hidden_at)
    WHERE status = 'HIDDEN' AND hidden_at IS NOT NULL;

-- 2. Ràng buộc 1 media chỉ được gắn vào duy nhất 1 bài đăng
CREATE UNIQUE INDEX IF NOT EXISTS uq_market_post_media_asset
    ON market_post_media (media_asset_id);

-- 3. Nâng giới hạn dung lượng file chat từ 10 MiB lên 100 MiB (hỗ trợ video 100 MiB theo mục 1.2 & 7.2)
ALTER TABLE chat_attachments
    DROP CONSTRAINT IF EXISTS chat_attachments_size_bytes_check;

ALTER TABLE chat_attachments
    ADD CONSTRAINT chat_attachments_size_bytes_check
        CHECK (size_bytes BETWEEN 0 AND 104857600);

-- 4. Bảng phiên soạn thảo upload (UploadSession)
CREATE TABLE IF NOT EXISTS media_upload_sessions (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_id        UUID NOT NULL REFERENCES users(id),
    purpose         VARCHAR(20) NOT NULL CHECK (purpose IN ('LISTING', 'CHAT')),
    conversation_id UUID REFERENCES conversations(id),
    expires_at      TIMESTAMPTZ NOT NULL,
    closed          BOOLEAN NOT NULL DEFAULT FALSE,
    version         BIGINT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_media_session_chat_conversation CHECK (
        (purpose = 'LISTING' AND conversation_id IS NULL) OR
        (purpose = 'CHAT' AND conversation_id IS NOT NULL)
    )
);

CREATE INDEX IF NOT EXISTS idx_media_upload_sessions_owner
    ON media_upload_sessions (owner_id, closed, expires_at);

CREATE INDEX IF NOT EXISTS idx_media_upload_sessions_expired
    ON media_upload_sessions (expires_at)
    WHERE closed = FALSE;

-- 5. Bảng theo dõi nguồn upload & trạng thái binding (MediaUpload)
CREATE TABLE IF NOT EXISTS media_uploads (
    id                     UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    session_id             UUID NOT NULL REFERENCES media_upload_sessions(id),
    owner_id               UUID NOT NULL REFERENCES users(id),
    request_id             UUID NOT NULL,
    purpose                VARCHAR(20) NOT NULL CHECK (purpose IN ('LISTING', 'CHAT')),
    kind                   VARCHAR(20) NOT NULL CHECK (kind IN ('IMAGE', 'VIDEO', 'FILE')),
    status                 VARCHAR(30) NOT NULL CHECK (
        status IN (
            'PENDING_UPLOAD', 'PROCESSING', 'READY',
            'REJECTED', 'FAILED', 'CANCELLED', 'EXPIRED', 'DELETING', 'DELETED'
        )
    ),
    mode                   VARCHAR(20) NOT NULL CHECK (mode IN ('POST', 'MULTIPART')),
    filename               VARCHAR(255) NOT NULL,
    declared_type          VARCHAR(100) NOT NULL,
    source_size            BIGINT NOT NULL CHECK (source_size > 0),
    source_sha256          VARCHAR(64) NOT NULL CHECK (source_sha256 ~ '^[0-9a-f]{64}$'),
    source_bucket          VARCHAR(120) NOT NULL,
    source_key             VARCHAR(500) NOT NULL,
    source_version         VARCHAR(200),
    multipart_id           VARCHAR(500),
    credential_expires_at  TIMESTAMPTZ,
    confirmed_at           TIMESTAMPTZ,
    processed_at           TIMESTAMPTZ,
    media_asset_id         UUID REFERENCES media_assets(id),
    chat_attachment_id     UUID REFERENCES chat_attachments(id),
    listing_id             UUID REFERENCES market_posts(id) ON DELETE SET NULL,
    message_id             UUID REFERENCES messages(id) ON DELETE SET NULL,
    error_code             VARCHAR(100),
    version                BIGINT NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_media_uploads_owner_request UNIQUE (owner_id, request_id)
);

CREATE INDEX IF NOT EXISTS idx_media_uploads_session
    ON media_uploads (session_id);

CREATE INDEX IF NOT EXISTS idx_media_uploads_owner_quota
    ON media_uploads (owner_id, created_at);

CREATE INDEX IF NOT EXISTS idx_media_uploads_status
    ON media_uploads (status, owner_id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_media_uploads_media_asset
    ON media_uploads (media_asset_id)
    WHERE media_asset_id IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_media_uploads_chat_attachment
    ON media_uploads (chat_attachment_id)
    WHERE chat_attachment_id IS NOT NULL;

-- 6. Bảng sổ cái object lưu trữ & ý định xóa bền vững (MediaObject)
CREATE TABLE IF NOT EXISTS media_objects (
    id               UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    upload_id        UUID NOT NULL REFERENCES media_uploads(id),
    bucket           VARCHAR(120) NOT NULL,
    object_key       VARCHAR(500) NOT NULL,
    role             VARCHAR(20) NOT NULL CHECK (role IN ('SOURCE', 'ORIGINAL', 'DISPLAY', 'THUMBNAIL')),
    attempt_token    UUID,
    mime_type        VARCHAR(100),
    file_size        BIGINT,
    sha256           VARCHAR(64),
    width            INTEGER,
    height           INTEGER,
    duration_ms      BIGINT,
    retained         BOOLEAN NOT NULL DEFAULT TRUE,
    delete_requested BOOLEAN NOT NULL DEFAULT FALSE,
    delete_after     TIMESTAMPTZ NOT NULL,
    deleted_at       TIMESTAMPTZ,
    version          BIGINT NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_media_objects_upload
    ON media_objects (upload_id);

CREATE INDEX IF NOT EXISTS idx_media_objects_cleanup_due
    ON media_objects (delete_after)
    WHERE delete_requested = TRUE AND deleted_at IS NULL;

-- 7. Bảng công việc xử lý kiểm dịch & chuyển mã (MediaJob)
CREATE TABLE IF NOT EXISTS media_jobs (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    upload_id       UUID NOT NULL UNIQUE REFERENCES media_uploads(id),
    status          VARCHAR(20) NOT NULL CHECK (status IN ('WAITING', 'RUNNING', 'DONE', 'FAILED', 'CANCELLED')),
    attempts        INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    lease_token     UUID,
    lease_until     TIMESTAMPTZ,
    dispatched_at   TIMESTAMPTZ,
    error_code      VARCHAR(100),
    version         BIGINT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_media_jobs_due
    ON media_jobs (status, next_attempt_at, lease_until);

-- 8. Bảng transactional outbox đẩy job sang RabbitMQ (MediaOutbox)
CREATE TABLE IF NOT EXISTS media_outbox (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    job_id          UUID NOT NULL REFERENCES media_jobs(id),
    routing_key     VARCHAR(80) NOT NULL,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    lease_token     UUID,
    lease_until     TIMESTAMPTZ,
    sent_at         TIMESTAMPTZ,
    attempts        INTEGER NOT NULL DEFAULT 0,
    version         BIGINT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_media_outbox_due
    ON media_outbox (next_attempt_at)
    WHERE sent_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_media_outbox_stalled
    ON media_outbox (created_at)
    WHERE sent_at IS NULL;
