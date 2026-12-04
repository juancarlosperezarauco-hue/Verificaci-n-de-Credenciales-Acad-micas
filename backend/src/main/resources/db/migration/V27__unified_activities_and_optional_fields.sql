ALTER TABLE academic_records ADD COLUMN additional_fields TEXT NOT NULL DEFAULT '[]';
ALTER TABLE academic_records ADD CONSTRAINT uq_record_activity_owner UNIQUE(id,tenant_id,student_id,program_id);
ALTER TABLE academic_programs ADD COLUMN creation_key UUID;
CREATE UNIQUE INDEX uq_activity_creation_key ON academic_programs(tenant_id,creation_key) WHERE creation_key IS NOT NULL;

CREATE TABLE activity_issuance_batches (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id), program_id UUID NOT NULL,
 operation_key UUID NOT NULL, payload_hash VARCHAR(64) NOT NULL, created_by UUID NOT NULL,
 credential_type VARCHAR(60) NOT NULL, document_title VARCHAR(220) NOT NULL, template_version_id UUID,
 common_fields TEXT NOT NULL DEFAULT '[]',
 created_at TIMESTAMPTZ NOT NULL,
 FOREIGN KEY(program_id,tenant_id) REFERENCES academic_programs(id,tenant_id),
 FOREIGN KEY(created_by,tenant_id) REFERENCES app_users(id,tenant_id),
 FOREIGN KEY(template_version_id,tenant_id) REFERENCES document_templates(id,tenant_id),
 UNIQUE(tenant_id,operation_key), UNIQUE(id,tenant_id,program_id)
);

ALTER TABLE credentials ADD COLUMN activity_id UUID;
ALTER TABLE credentials ADD COLUMN activity_record_id UUID;
ALTER TABLE credentials ADD COLUMN activity_batch_id UUID;
ALTER TABLE credentials ADD COLUMN activity_name_snapshot VARCHAR(180);
ALTER TABLE credentials ADD COLUMN additional_fields TEXT NOT NULL DEFAULT '[]';
ALTER TABLE credentials ADD CONSTRAINT fk_credential_activity FOREIGN KEY(activity_id,tenant_id) REFERENCES academic_programs(id,tenant_id);
ALTER TABLE credentials ADD CONSTRAINT fk_credential_activity_record FOREIGN KEY(activity_record_id,tenant_id,student_account_id,activity_id) REFERENCES academic_records(id,tenant_id,student_id,program_id);
ALTER TABLE credentials ADD CONSTRAINT fk_credential_activity_batch FOREIGN KEY(activity_batch_id,tenant_id,activity_id) REFERENCES activity_issuance_batches(id,tenant_id,program_id);
ALTER TABLE credentials ADD CONSTRAINT ck_credential_activity_context CHECK (
 (activity_id IS NULL AND activity_record_id IS NULL AND activity_batch_id IS NULL AND activity_name_snapshot IS NULL)
 OR (activity_id IS NOT NULL AND activity_record_id IS NOT NULL AND activity_batch_id IS NOT NULL AND activity_name_snapshot IS NOT NULL AND student_account_id IS NOT NULL AND source_request_id IS NULL)
);
CREATE INDEX idx_credential_activity ON credentials(tenant_id,activity_id,created_at DESC);
CREATE INDEX idx_credential_activity_batch ON credentials(activity_batch_id);
