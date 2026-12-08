CREATE TABLE turn_credential_leases (
    credential_id uuid PRIMARY KEY,
    expires_at timestamptz NOT NULL
);
CREATE TABLE turn_revocation_outbox (
    credential_id uuid PRIMARY KEY,
    deny_until timestamptz NOT NULL,
    attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX turn_revocation_due ON turn_revocation_outbox(next_attempt_at);
