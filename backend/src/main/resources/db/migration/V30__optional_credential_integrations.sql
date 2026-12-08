CREATE TABLE blockchain_anchor_tasks (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    document_hash VARCHAR(64) NOT NULL,
    state VARCHAR(16) NOT NULL CHECK (state IN ('PENDING','CONFIRMED','FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    transaction_hash VARCHAR(66), chain_id BIGINT, contract_address VARCHAR(42),
    block_number BIGINT, block_hash VARCHAR(66), confirmed_at TIMESTAMP WITH TIME ZONE,
    version BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY (id,tenant_id) REFERENCES credentials(id,tenant_id),
    CHECK (state <> 'CONFIRMED' OR (transaction_hash IS NOT NULL AND chain_id IS NOT NULL AND contract_address IS NOT NULL AND block_number IS NOT NULL AND block_hash IS NOT NULL AND confirmed_at IS NOT NULL))
);
CREATE INDEX ix_anchor_due ON blockchain_anchor_tasks (state,next_attempt_at,created_at);
CREATE TABLE credential_ipfs_archives (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    document_hash VARCHAR(64) NOT NULL,
    cid VARCHAR(120) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    FOREIGN KEY (id,tenant_id) REFERENCES credentials(id,tenant_id)
);
