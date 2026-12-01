ALTER TABLE user_mfa ADD COLUMN pending_recovery_id UUID;

CREATE TABLE mfa_account_recovery_requests (
 id UUID PRIMARY KEY,
 user_id UUID NOT NULL REFERENCES app_users(id),
 tenant_id UUID REFERENCES tenants(id),
 generation UUID NOT NULL,
 token_hash VARCHAR(64) NOT NULL UNIQUE CHECK (length(token_hash)=64),
 status VARCHAR(24) NOT NULL CHECK (status IN ('PENDING_REVIEW','APPROVED','REJECTED','COMPLETED','CANCELLED','EXPIRED')),
 reason VARCHAR(24) NOT NULL CHECK (reason IN ('DEVICE_LOST','BACKUP_CODES_LOST','BOTH_LOST')),
 created_at TIMESTAMPTZ NOT NULL,
 expires_at TIMESTAMPTZ NOT NULL CHECK (expires_at>created_at),
 completed_at TIMESTAMPTZ,
 pending_secret_hash VARCHAR(64),
 attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5),
 version BIGINT NOT NULL DEFAULT 0,
 UNIQUE(id,user_id)
);
CREATE UNIQUE INDEX uq_mfa_account_recovery_active ON mfa_account_recovery_requests(user_id)
 WHERE status IN ('PENDING_REVIEW','APPROVED');
CREATE INDEX idx_mfa_recovery_user_created ON mfa_account_recovery_requests(user_id,created_at DESC);
CREATE INDEX idx_mfa_recovery_status_created ON mfa_account_recovery_requests(status,created_at DESC);
CREATE INDEX idx_mfa_recovery_expiry ON mfa_account_recovery_requests(expires_at);

CREATE TABLE mfa_account_recovery_reviews (
 id UUID PRIMARY KEY,
 request_id UUID NOT NULL,
 target_user_id UUID NOT NULL,
 reviewer_id UUID NOT NULL REFERENCES app_users(id),
 reviewer_generation UUID NOT NULL,
 decision VARCHAR(12) NOT NULL CHECK (decision IN ('APPROVE','REJECT')),
 method VARCHAR(30) CHECK (method IN ('IN_PERSON','INSTITUTIONAL_CONTACT')),
 identity_confirmed BOOLEAN NOT NULL,
 created_at TIMESTAMPTZ NOT NULL,
 FOREIGN KEY(request_id,target_user_id) REFERENCES mfa_account_recovery_requests(id,user_id) ON DELETE CASCADE,
 UNIQUE(request_id,reviewer_id),
 CHECK (reviewer_id<>target_user_id),
 CHECK (decision<>'APPROVE' OR (method IS NOT NULL AND identity_confirmed))
);
CREATE INDEX idx_mfa_recovery_reviewer ON mfa_account_recovery_reviews(reviewer_id);
