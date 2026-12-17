-- 东华大学报修系统 | MySQL 8.0.44 / InnoDB | 仅补齐一级校区和故障类别
-- 在 01b_dictionary.sql 建表之后，使用已选定目标库的独立连接完整执行。
-- 部署时先于应用启动执行。遇错停止并 ROLLBACK，不要使用忽略错误继续执行的模式。
-- 不指定 ID，不更新、删除或重新启用已有记录。已有停用项由管理员决定是否恢复。
-- 二级楼栋和三级报修地点、维修技能及服务区域均需管理员另行维护。
SET NAMES utf8mb4 COLLATE utf8mb4_0900_as_cs;
SET TRANSACTION ISOLATION LEVEL REPEATABLE READ;
START TRANSACTION;

-- 名称没有唯一索引，沿用 M1 字典写入的锁定顺序，先锁定两张字典，再检查缺项。
SELECT id FROM campus_location ORDER BY id FOR UPDATE;
SELECT id FROM fault_category ORDER BY id FOR UPDATE;

INSERT INTO campus_location (parent_id, `level`, name, status, created_at, updated_at)
SELECT NULL, 1, seed.campus_name, 'ENABLED', UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)
FROM (
    SELECT '松江校区' AS campus_name
    UNION ALL SELECT '延安路校区'
) AS seed
LEFT JOIN campus_location AS existing
    ON existing.`level` = 1 AND existing.parent_id IS NULL
    AND TRIM(existing.name) = seed.campus_name
WHERE existing.id IS NULL
ORDER BY seed.campus_name;

SELECT ROW_COUNT() AS added_campuses;

-- 左列为新库名称，右列为复用名称（英文逗号分隔，逐项精确匹配，不做模糊包含）。
-- 兼容两份 2026-12-14 快照：门窗覆盖门锁、门体和窗户，水电覆盖开关、电路、水管；
-- 照明覆盖灯具，旧名称“门把手断了”按门体配件处理。只跳过种子，不改原名称和技能。
-- 同一问题的具体表现由报修人填写；宿舍及公共区域优先按设施类型归类。
INSERT INTO fault_category (name, status, created_at, updated_at)
SELECT seed.seed_name, 'ENABLED', UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)
FROM (
    SELECT '门锁故障' AS seed_name, '门锁,门窗故障,门锁维修,锁具故障,宿舍门锁故障,门窗,锁具,宿舍门锁' AS equivalents
    UNION ALL
    SELECT '门体及配件故障', '门体及配件,门窗故障,门体故障,门把手断了,门把手故障,门及配件故障,宿舍门窗故障,门窗,门体,门把手,门及配件,宿舍门窗'
    UNION ALL
    SELECT '窗户故障', '窗户,门窗故障,宿舍门窗故障,窗户维修,窗体故障,门窗,宿舍门窗,窗体'
    UNION ALL
    SELECT '桌椅故障', '桌椅,桌椅维修,课桌椅故障,家具故障,课桌椅,家具'
    UNION ALL
    SELECT '柜体及其他家具故障', '柜体及其他家具,柜体故障,公共家具故障,宿舍家具故障,家具故障,其他家具故障,柜体,公共家具,宿舍家具,家具,其他家具'
    UNION ALL
    SELECT '床具故障', '床具,床铺配件故障,床铺故障,宿舍床具故障,床架故障,床铺配件,床铺,宿舍床具,床架'
    UNION ALL
    SELECT '灯具故障', '灯具,照明故障,公共照明故障,灯光故障,照明设备故障,照明,公共照明,灯光,照明设备'
    UNION ALL
    SELECT '开关及插座故障', '开关及插座,水电故障,电源插座故障,开关故障,插座故障,开关插座故障,水电,电源插座,开关,插座,开关插座'
    UNION ALL
    SELECT '电路故障', '电路,水电故障,电力故障,供电故障,线路故障,水电,电力,供电,线路'
    UNION ALL
    SELECT '水管故障', '水管,水电故障,水龙头故障,给水故障,供水故障,水电,水龙头,给水,供水'
    UNION ALL
    SELECT '排水设施故障', '排水设施,下水道堵塞,排水故障,管道疏通,排水'
    UNION ALL
    SELECT '卫生间设施故障', '卫生间设施,宿舍卫生设施故障,洁具故障,卫浴设施故障,宿舍卫生设施,洁具,卫浴设施'
    UNION ALL
    SELECT '热水设施故障', '热水设施,热水器故障,热水供应故障,热水器,热水供应'
    UNION ALL
    SELECT '空调故障', '空调,空调维修,空调设备故障,空调设备'
    UNION ALL
    SELECT '风扇及通风设备故障', '风扇及通风设备,风扇故障,通风设备故障,通风故障,电风扇故障,风扇,通风设备,通风,电风扇'
    UNION ALL
    SELECT '供暖设施故障', '供暖设施,暖气故障,供暖故障,暖气,供暖'
    UNION ALL
    SELECT '多媒体设备故障', '多媒体设备,投影设备故障,显示设备故障,音响设备故障,教学多媒体故障,投影仪故障,投影设备,显示设备,音响设备,教学多媒体,投影仪'
    UNION ALL
    SELECT '实验设备故障', '实验设备,实验室设备故障,实验仪器故障,实验室设备,实验仪器'
    UNION ALL
    SELECT '网络故障', '网络,网络接口故障,校园网故障,网络维修,网络接口,校园网'
    UNION ALL
    SELECT '计算机设备故障', '计算机设备,电脑故障,计算机故障,电脑,计算机'
    UNION ALL
    SELECT '打印设备故障', '打印设备,打印机故障,打印复印设备故障,打印机,打印复印设备'
    UNION ALL
    SELECT '公共电子设备故障', '公共电子设备,公共电子设施故障,公共电子设施'
    UNION ALL
    SELECT '电梯故障', '电梯,电梯维修'
    UNION ALL
    SELECT '楼梯及扶手故障', '楼梯及扶手,楼梯故障,扶手故障,楼梯,扶手'
    UNION ALL
    SELECT '地面及地砖故障', '地面及地砖,地面故障,地砖故障,地面,地砖'
    UNION ALL
    SELECT '墙面及天花板故障', '墙面及天花板,墙面故障,天花板故障,吊顶故障,墙面,天花板,吊顶'
    UNION ALL
    SELECT '屋顶及防水设施故障', '屋顶及防水设施,屋顶漏水,屋面防水故障,屋顶故障,屋面防水,屋顶'
    UNION ALL
    SELECT '体育设施故障', '体育设施,体育器材故障,运动设施故障,体育器材,运动设施'
    UNION ALL
    SELECT '公共区域设施故障', '公共区域设施,公共设施故障,校园公共设施故障,公共设施,校园公共设施'
    UNION ALL
    SELECT '消防设施异常', '消防设施故障,消防设备故障,消防设施,消防设备'
    UNION ALL
    SELECT '安全防护设施故障', '安全防护设施,安防设施故障,安全设施故障,安防设施,安全设施'
    UNION ALL
    SELECT '其他故障', '其他,其它故障,其它,其他维修'
) AS seed
LEFT JOIN fault_category AS existing
    ON TRIM(existing.name) = seed.seed_name
    OR FIND_IN_SET(TRIM(existing.name), seed.equivalents) > 0
WHERE existing.id IS NULL
ORDER BY seed.seed_name;

SELECT ROW_COUNT() AS added_categories;
COMMIT;
