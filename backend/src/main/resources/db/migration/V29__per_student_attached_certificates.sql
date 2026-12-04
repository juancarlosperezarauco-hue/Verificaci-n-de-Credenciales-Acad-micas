ALTER TABLE credentials ADD COLUMN delivery_mode VARCHAR(20) NOT NULL DEFAULT 'GENERATED';
ALTER TABLE activity_issuance_batches ADD COLUMN delivery_mode VARCHAR(20) NOT NULL DEFAULT 'GENERATED';
ALTER TABLE credentials ADD CONSTRAINT ck_credential_delivery_mode CHECK (delivery_mode IN ('GENERATED','ATTACHED'));
ALTER TABLE activity_issuance_batches ADD CONSTRAINT ck_activity_delivery_mode CHECK (delivery_mode IN ('GENERATED','ATTACHED'));
ALTER TABLE credentials ADD CONSTRAINT ck_attached_credential_no_template CHECK (delivery_mode<>'ATTACHED' OR template_version_id IS NULL);
ALTER TABLE activity_issuance_batches ADD CONSTRAINT ck_attached_batch_no_template CHECK (delivery_mode<>'ATTACHED' OR template_version_id IS NULL);
