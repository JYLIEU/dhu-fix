-- M1-04A：仅文件元数据，无附件归属字段或生产初始化数据。
-- id/owner_id 使用全组 BIGINT 规范，object_key 最长为 uploads/ + 64位随机十六进制 + 后缀。
-- VARCHAR(128) 为当前随机 Key 留余量，media_type(32) 足以容纳 JPEG/PNG MIME。
-- size 为重新编码后的真实字节数；04A 只允许 UNBOUND，后续状态需评审迁移。
-- expires_at 必填以保证每个未绑定对象有期限；时间均为服务端 UTC。
CREATE TABLE file_metadata (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    object_key VARCHAR(128) NOT NULL,
    media_type VARCHAR(32) NOT NULL,
    size BIGINT NOT NULL,
    binding_state VARCHAR(16) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT uk_file_object_key UNIQUE (object_key),
    CONSTRAINT chk_file_owner CHECK (owner_id > 0),
    CONSTRAINT chk_file_size CHECK (size > 0),
    CONSTRAINT chk_file_media CHECK (media_type IN ('image/jpeg', 'image/png')),
    CONSTRAINT chk_file_state CHECK (binding_state = 'UNBOUND')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
