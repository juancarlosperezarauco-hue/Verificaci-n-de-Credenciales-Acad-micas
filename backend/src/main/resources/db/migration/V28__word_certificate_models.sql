ALTER TABLE document_templates ADD COLUMN word_object_key TEXT;
ALTER TABLE document_templates ADD COLUMN word_file_name VARCHAR(180);
ALTER TABLE document_templates ADD CONSTRAINT ck_word_model_complete CHECK ((word_object_key IS NULL) = (word_file_name IS NULL));
CREATE INDEX idx_template_word_object ON document_templates(word_object_key) WHERE word_object_key IS NOT NULL;
