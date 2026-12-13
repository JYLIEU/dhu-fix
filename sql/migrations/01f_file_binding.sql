-- M1, MySQL 8.0.16+. Run once AFTER 01d in a maintenance window with all writers stopped.
-- Fail on the first error. Verify the original table matches 01d (no added FKs/triggers).
-- Never enable cleanup before reconciling historical M2 attachments.
-- Replace the table atomically, retaining the original table AND all its CHECK constraints.
CREATE TABLE file_metadata_m1_next (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    object_key VARCHAR(128) NOT NULL,
    media_type VARCHAR(32) NOT NULL,
    size BIGINT NOT NULL,
    binding_state VARCHAR(16) NOT NULL,
    bound_order_id BIGINT NULL,
    expires_at DATETIME(3) NOT NULL COMMENT 'Original unbound deadline, ignored after binding',
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT uk_file_object_key UNIQUE (object_key),
    KEY idx_file_expiry (binding_state, expires_at, id),
    CONSTRAINT chk_m1_file_owner CHECK (owner_id > 0),
    CONSTRAINT chk_m1_file_size CHECK (size > 0),
    CONSTRAINT chk_m1_file_media CHECK (media_type IN ('image/jpeg', 'image/png')),
    CONSTRAINT chk_m1_file_binding CHECK (
        (binding_state = 'UNBOUND' AND bound_order_id IS NULL) OR
        (binding_state = 'BOUND' AND bound_order_id IS NOT NULL AND bound_order_id > 0)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;

INSERT INTO file_metadata_m1_next
    (id, owner_id, object_key, media_type, size, binding_state, expires_at, created_at, updated_at)
SELECT id, owner_id, object_key, media_type, size, binding_state, expires_at, created_at, updated_at
FROM file_metadata;

-- Preserve the high-water mark even when the last generated ID was deleted.
SET @m1_stats_expiry = @@SESSION.information_schema_stats_expiry;
SET SESSION information_schema_stats_expiry = 0;
SELECT AUTO_INCREMENT INTO @m1_next_file_id FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name = 'file_metadata';
SET SESSION information_schema_stats_expiry = @m1_stats_expiry;
SET @m1_file_ddl = CONCAT('ALTER TABLE file_metadata_m1_next AUTO_INCREMENT = ', @m1_next_file_id);
PREPARE m1_file_stmt FROM @m1_file_ddl;
EXECUTE m1_file_stmt;
DEALLOCATE PREPARE m1_file_stmt;

RENAME TABLE file_metadata TO file_metadata_m1_before_binding,
             file_metadata_m1_next TO file_metadata;
