CREATE TABLE chat_attachments (
    id uuid PRIMARY KEY,
    conversation_id uuid NOT NULL REFERENCES conversations(id),
    owner_id uuid NOT NULL REFERENCES users(id),
    filename varchar(255) NOT NULL,
    declared_type varchar(100) NOT NULL,
    content_type varchar(100),
    size_bytes bigint NOT NULL CHECK (size_bytes BETWEEN 0 AND 10485760),
    sha256 varchar(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    state varchar(24) NOT NULL CHECK (state IN ('PENDING_UPLOAD','UPLOADING','QUARANTINED','SCANNING','AVAILABLE','REJECTED','CANCELLED')),
    object_key varchar(200),
    object_version varchar(200),
    candidate_key varchar(200),
    lease_token uuid,
    lease_until timestamptz,
    scan_attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0
);
CREATE INDEX chat_attachments_owner_quota ON chat_attachments(owner_id, created_at);
CREATE INDEX chat_attachments_work ON chat_attachments(state, next_attempt_at);
ALTER TABLE messages ADD COLUMN attachment_id uuid REFERENCES chat_attachments(id);
CREATE UNIQUE INDEX messages_attachment_once ON messages(attachment_id) WHERE attachment_id IS NOT NULL;
ALTER TABLE messages ADD CONSTRAINT messages_kind_attachment CHECK (
    (kind = 'TEXT' AND attachment_id IS NULL) OR (kind = 'FILE' AND attachment_id IS NOT NULL)
);
