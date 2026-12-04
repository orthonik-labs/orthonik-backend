-- Refresh tokens: one row per issued token.
-- All tokens from one login share a family_id and are rotated on every use.
-- Only the SHA-256 hash of a token is stored, never the token itself.
CREATE TABLE refresh_tokens (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY,
    user_id            UUID        NOT NULL,
    family_id          UUID        NOT NULL,
    token_hash         VARCHAR(64) NOT NULL,
    status             VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    issued_at          TIMESTAMPTZ NOT NULL,
    expires_at         TIMESTAMPTZ NOT NULL,
    session_expires_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_refresh_tokens PRIMARY KEY (id),
    CONSTRAINT fk_refresh_tokens_users FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT chk_refresh_tokens_status CHECK (status IN ('ACTIVE', 'ROTATED', 'REVOKED')),
    CONSTRAINT chk_refresh_tokens_expiry CHECK (expires_at > issued_at)
);

CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens (user_id);
CREATE INDEX idx_refresh_tokens_family_id ON refresh_tokens (family_id);

-- A family can have at most one ACTIVE token. This is a database-level guard
-- against two concurrent refreshes both succeeding with the same token.
CREATE UNIQUE INDEX uk_refresh_tokens_family_active ON refresh_tokens (family_id) WHERE status = 'ACTIVE';
