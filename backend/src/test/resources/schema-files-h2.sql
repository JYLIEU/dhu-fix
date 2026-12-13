-- M1-04A 专属内存测试结构，不加载其他模块 Schema。
CREATE TABLE IF NOT EXISTS file_metadata (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT NOT NULL CHECK (owner_id > 0),
    object_key VARCHAR(128) NOT NULL UNIQUE,
    media_type VARCHAR(32) NOT NULL CHECK (media_type IN ('image/jpeg','image/png')),
    size BIGINT NOT NULL CHECK (size > 0),
    binding_state VARCHAR(16) NOT NULL,
    bound_order_id BIGINT,
    CHECK ((binding_state='UNBOUND' AND bound_order_id IS NULL) OR
           (binding_state='BOUND' AND bound_order_id IS NOT NULL AND bound_order_id > 0)),
    expires_at TIMESTAMP(3) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL
);
