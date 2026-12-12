-- M1/M2 共享 worker_profile 表的兼容补丁（集成修复）。
-- 背景：01c_worker_directory.sql（M1）与 02_workorder.sql（M2）都定义 worker_profile，
--      但列集合不同：M1 需要 base_location_id/created_at/updated_at，M2 需要
--      category_id/location_id/proficiency。二选一都会让另一模块查询失败。
-- 处理：在 01c 之后、02 之前执行本脚本，把 worker_profile 扩展为两者的并集；
--      02 中的 CREATE TABLE IF NOT EXISTS 随后成为空操作，种子数据可以正常插入。
-- 执行顺序：01 → 01b → 01c → 01d → 01e → 02 → 03 → 03b → 04
ALTER TABLE worker_profile
    ADD COLUMN category_id BIGINT NULL COMMENT 'M2 主修故障类别ID',
    ADD COLUMN location_id BIGINT NULL COMMENT 'M2 服务区域位置ID',
    ADD COLUMN proficiency INT NOT NULL DEFAULT 80 COMMENT 'M2 技能等级 0-100',
    ADD KEY idx_worker_eligible (on_duty, category_id, location_id, active_count),
    MODIFY COLUMN created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    MODIFY COLUMN updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3);
