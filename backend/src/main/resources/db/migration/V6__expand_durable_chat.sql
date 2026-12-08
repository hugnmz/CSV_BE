-- Additive schema; historical message IDs/content/sequence remain unchanged.
SET LOCAL lock_timeout = '1s';
ALTER TABLE messages ADD COLUMN client_message_id UUID;
ALTER TABLE messages ADD COLUMN kind VARCHAR(20) NOT NULL DEFAULT 'TEXT';
ALTER TABLE messages ADD COLUMN metadata JSONB NOT NULL DEFAULT '{"version":1}'::jsonb;
CREATE TABLE chat_counters (
    conversation_id UUID PRIMARY KEY REFERENCES conversations(id) ON DELETE CASCADE,
    last_sequence BIGINT NOT NULL CHECK (last_sequence >= 0)
);
CREATE TABLE chat_receipts (
    message_id UUID PRIMARY KEY REFERENCES messages(id) ON DELETE CASCADE,
    recipient_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    received_at TIMESTAMPTZ NOT NULL,
    read_at TIMESTAMPTZ
);
CREATE TABLE chat_read_watermarks (
    conversation_id UUID NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    sequence_number BIGINT NOT NULL CHECK (sequence_number > 0),
    read_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (conversation_id, user_id)
);
-- Activation is deliberately separate from schema expansion.
CREATE TABLE chat_rollout (id BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (id), enabled BOOLEAN NOT NULL DEFAULT FALSE);
INSERT INTO chat_rollout(id, enabled) VALUES (TRUE, FALSE);
-- Existing IDs/content/sequence and legacy receipts are untouched.
-- Legacy DELIVERED is NOT proof of receipt and is not copied to chat_receipts.

CREATE TABLE chat_event_outbox (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipient_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    destination VARCHAR(32) NOT NULL CHECK (destination IN ('/queue/messages', '/queue/receipts')),
    payload JSONB NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_chat_event_due ON chat_event_outbox(next_attempt_at, id);
-- Once cut over, stale legacy writers fail instead of corrupting sequence allocation.
CREATE FUNCTION guard_chat_writer() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (SELECT enabled FROM chat_rollout WHERE id = TRUE) AND NEW.client_message_id IS NULL THEN
        RAISE EXCEPTION 'legacy chat writer is fenced' USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER chat_writer_fence BEFORE INSERT ON messages
FOR EACH ROW EXECUTE FUNCTION guard_chat_writer();
