-- M1 字典表。只提供 DDL，不包含业务初始化数据。
-- level: 1 校区，2 楼栋，3 末级报修地点（房间或公共区域）。
-- 跨行层级及祖先启用校验由 DictionaryService 查询执行。
CREATE TABLE campus_location (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    parent_id BIGINT NULL,
    level INT NOT NULL,
    name VARCHAR(64) NOT NULL,
    x_meter DECIMAL(12, 2) NULL,
    y_meter DECIMAL(12, 2) NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    INDEX idx_location_parent (parent_id),
    CONSTRAINT chk_location_level CHECK (level IN (1, 2, 3)),
    CONSTRAINT chk_location_status CHECK (status IN ('ENABLED', 'DISABLED')),
    CONSTRAINT chk_location_parent CHECK (
        (level = 1 AND parent_id IS NULL) OR
        (level IN (2, 3) AND parent_id IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;

CREATE TABLE fault_category (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT chk_category_status CHECK (status IN ('ENABLED', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs;
