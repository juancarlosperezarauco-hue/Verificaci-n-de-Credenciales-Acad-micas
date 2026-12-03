ALTER TABLE credentials ADD CONSTRAINT uq_credential_global_student UNIQUE (id,student_account_id);

CREATE TABLE credential_shares (
 id UUID PRIMARY KEY,
 student_id UUID NOT NULL REFERENCES student_accounts(id),
 label VARCHAR(140) NOT NULL,
 token_hash VARCHAR(64) NOT NULL UNIQUE CHECK(length(token_hash)=64),
 created_at TIMESTAMPTZ NOT NULL,
 expires_at TIMESTAMPTZ CHECK(expires_at IS NULL OR expires_at>created_at),
 revoked_at TIMESTAMPTZ,
 version BIGINT NOT NULL DEFAULT 0,
 UNIQUE(id,student_id)
);
CREATE INDEX idx_credential_shares_owner ON credential_shares(student_id,created_at DESC);

CREATE TABLE credential_share_items (
 share_id UUID NOT NULL,
 student_id UUID NOT NULL,
 credential_id UUID NOT NULL,
 position INTEGER NOT NULL CHECK(position>=0 AND position<200),
 PRIMARY KEY(share_id,credential_id),
 UNIQUE(share_id,position),
 FOREIGN KEY(share_id,student_id) REFERENCES credential_shares(id,student_id) ON DELETE CASCADE,
 FOREIGN KEY(credential_id,student_id) REFERENCES credentials(id,student_account_id)
);
