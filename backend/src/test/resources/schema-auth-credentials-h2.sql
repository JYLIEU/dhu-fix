-- 仅供认证写入测试验证档案→账号锁序，不包含维修业务数据。
CREATE TABLE worker_profile(id BIGINT PRIMARY KEY,user_id BIGINT NOT NULL UNIQUE);
