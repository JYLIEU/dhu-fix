-- M1 人员目录。只提供 DDL，不包含人员或账号初始化数据。
-- 执行前需已有 sys_user、字典表；跨表关系通过 M1 服务校验。
-- 所有资格写入先在同一事务内锁 worker_profile，多档案按 ID 升序。
CREATE TABLE worker_profile (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    base_location_id BIGINT NULL COMMENT '可空；非空时应为启用校区下的启用楼栋',
    on_duty BOOLEAN NOT NULL DEFAULT FALSE,
    capacity INT NOT NULL COMMENT '必须显式配置，不提供隐含接单容量',
    active_count INT NOT NULL DEFAULT 0,
    last_assigned_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT uk_worker_user UNIQUE (user_id),
    CONSTRAINT chk_worker_capacity CHECK (capacity >= 0 AND active_count >= 0 AND active_count <= capacity)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE worker_skill (
    worker_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    proficiency INT NOT NULL,
    CONSTRAINT uk_worker_skill UNIQUE (worker_id, category_id),
    CONSTRAINT chk_worker_proficiency CHECK (proficiency BETWEEN 0 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE worker_area (
    worker_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    CONSTRAINT uk_worker_area UNIQUE (worker_id, location_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
