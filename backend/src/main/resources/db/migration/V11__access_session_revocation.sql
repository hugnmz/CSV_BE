ALTER TABLE refresh_tokens ADD COLUMN session_id uuid;
UPDATE refresh_tokens SET session_id = id WHERE session_id IS NULL;
ALTER TABLE refresh_tokens ALTER COLUMN session_id SET NOT NULL;
CREATE INDEX refresh_tokens_session ON refresh_tokens(session_id);
CREATE TABLE access_token_revocations (
    fingerprint varchar(64) PRIMARY KEY,
    expires_at timestamptz NOT NULL
);
CREATE TABLE access_session_revocations (
    session_id uuid PRIMARY KEY,
    expires_at timestamptz NOT NULL
);
CREATE INDEX access_token_revocation_expiry ON access_token_revocations(expires_at);
CREATE INDEX access_session_revocation_expiry ON access_session_revocations(expires_at);
