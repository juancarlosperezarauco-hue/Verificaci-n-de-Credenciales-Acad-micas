CREATE TABLE platform_access_control (
 id INTEGER PRIMARY KEY CHECK (id=1)
);
INSERT INTO platform_access_control(id) VALUES(1);

CREATE TABLE platform_admin_invitations (
 id UUID PRIMARY KEY,
 user_id UUID NOT NULL UNIQUE REFERENCES app_users(id),
 creator_id UUID NOT NULL REFERENCES app_users(id),
 token_hash VARCHAR(64) NOT NULL UNIQUE CHECK(length(token_hash)=64),
 identity_confirmed BOOLEAN NOT NULL CHECK(identity_confirmed),
 created_at TIMESTAMPTZ NOT NULL,
 expires_at TIMESTAMPTZ NOT NULL CHECK(expires_at>created_at),
 accepted_at TIMESTAMPTZ,
 revoked_at TIMESTAMPTZ,
 pending_secret_hash VARCHAR(64),
 attempts INTEGER NOT NULL DEFAULT 0 CHECK(attempts BETWEEN 0 AND 5),
 version BIGINT NOT NULL DEFAULT 0,
 CHECK(creator_id<>user_id),
 CHECK(accepted_at IS NULL OR revoked_at IS NULL)
);
CREATE INDEX idx_platform_invite_expiry ON platform_admin_invitations(expires_at);
