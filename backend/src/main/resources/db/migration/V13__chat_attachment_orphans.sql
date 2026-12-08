-- A late worker may finish after a newer lease replaced both object references.
-- Keep independent deletion intents instead of overwriting the current serving key.
CREATE TABLE chat_attachment_orphans (
    object_key varchar(200) PRIMARY KEY,
    attachment_id uuid NOT NULL REFERENCES chat_attachments(id),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX chat_attachment_orphans_cleanup ON chat_attachment_orphans(created_at);
