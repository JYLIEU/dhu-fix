package com.dhu.fix.modules.maintenance;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.inventory.contracts.InventoryQueryService;
import com.dhu.fix.modules.maintenance.contracts.MaintenanceQueryService;
import com.dhu.fix.modules.stub.M3ActiveProfilesResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 维修记录/物料成本只读入口的校区权限隔离集成测试（对应 M4 第四轮 C2）。
 * <p>
 * 锁定 OrderAccessGuard 的管理员可见性口径：
 * SYS_ADMIN 全局可见；LOGISTICS_ADMIN 仅可见授权校区工单（按工单持久化 campus_id 判定）；
 * 无授权、跨校区、工单 campus_id 为空均拒绝；报修人本人与指派维修员的访问不受影响。
 */
@SpringBootTest
@ActiveProfiles(resolver = M3ActiveProfilesResolver.class)
class OrderCampusAccessIT {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MaintenanceQueryService maintenanceQueryService;
    @Autowired
    private InventoryQueryService inventoryQueryService;
    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    private final Actor sysAdmin = new Actor(3001L, Set.of(RoleCodes.SYS_ADMIN), false);
    private final Actor logisticsScoped = new Actor(3002L, Set.of(RoleCodes.LOGISTICS_ADMIN), false);
    private final Actor logisticsUnscoped = new Actor(3003L, Set.of(RoleCodes.LOGISTICS_ADMIN), false);
    private final Actor worker101 = new Actor(2001L, Set.of(RoleCodes.WORKER), false);
    private final Actor reporter = new Actor(2001L, Set.of(RoleCodes.REPORTER), false);

    /** H2 下补齐 M1 账号/校区表（共享 schema 缺列时按方言兜底）；MySQL 迁移已建好，直接跳过。 */
    private void prepareAuthSchema() {
        if (!datasourceUrl.startsWith("jdbc:h2")) {
            return;
        }
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user ("
                + "id BIGINT PRIMARY KEY, username VARCHAR(64) NOT NULL UNIQUE, password_hash VARCHAR(100), "
                + "display_name VARCHAR(100), status VARCHAR(16), created_at TIMESTAMP(3), updated_at TIMESTAMP(3))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_role ("
                + "id BIGINT PRIMARY KEY, role_code VARCHAR(32) NOT NULL UNIQUE, role_name VARCHAR(64))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user_role ("
                + "user_id BIGINT NOT NULL, role_id BIGINT NOT NULL, UNIQUE (user_id, role_id))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS campus_location ("
                + "id BIGINT PRIMARY KEY, parent_id BIGINT, level INT NOT NULL, name VARCHAR(64) NOT NULL, "
                + "status VARCHAR(16) NOT NULL DEFAULT 'ENABLED')");
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user_campus ("
                + "user_id BIGINT NOT NULL, campus_id BIGINT NOT NULL, created_by BIGINT NOT NULL, "
                + "created_at TIMESTAMP(3) NOT NULL, PRIMARY KEY (user_id, campus_id))");
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS base_location_id BIGINT");
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS created_at TIMESTAMP(3)");
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP(3)");
    }

    @BeforeEach
    void setUp() {
        prepareAuthSchema();
        jdbc.update("DELETE FROM stock_record");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM sys_user_campus");
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("DELETE FROM campus_location");

        // 两个根校区：10=松江（授权给 3002），20=延安路（未授权）；真库 created_at/updated_at 无默认值需显式给
        insertCampus(10L, "松江校区");
        insertCampus(20L, "延安路校区");

        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (2001, 'worker2001', 'x', '维修员2001', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (3001, 'sysadmin', 'x', '系统管理员', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (3002, 'logistics3002', 'x', '后勤3002', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (3003, 'logistics3003', 'x', '后勤3003', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES (1, 'WORKER', '维修工')");
        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES (2, 'LOGISTICS_ADMIN', '后勤管理员')");
        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES (3, 'SYS_ADMIN', '系统管理员')");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (2001, 1)");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (3001, 3)");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (3002, 2)");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (3003, 2)");
        jdbc.update("INSERT INTO sys_user_campus (user_id, campus_id, created_by, created_at) "
                + "VALUES (3002, 10, 3001, '2026-12-01 00:00:00')");

        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, capacity) VALUES (101, 2001, TRUE, 8)");
        // 工单 10 属校区 10（授权内），工单 20 属校区 20（跨校区），工单 30 无持久化校区
        insertOrder(10L, 10L);
        insertOrder(20L, 20L);
        insertOrder(30L, null);
        for (long orderId : new long[]{10L, 20L, 30L}) {
            jdbc.update("INSERT INTO repair_record (id, order_id, repair_round, worker_id, progress, diagnosis, measures, started_at) "
                    + "VALUES (" + orderId + ", " + orderId + ", 1, 101, 'PROCESSING', '原因', '措施', CURRENT_TIMESTAMP)");
        }
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        // 真库 sys_user_campus 有指向 sys_user 的外键，残留会挡住其他 IT 的账号清理
        jdbc.update("DELETE FROM sys_user_campus WHERE user_id IN (3001, 3002, 3003) OR created_by IN (3001, 3002, 3003)");
    }

    private void insertCampus(long id, String name) {
        // H2 共享 schema（M4）无 created_at/updated_at 列，按方言选择插入列表
        if (datasourceUrl.startsWith("jdbc:h2")) {
            jdbc.update("INSERT INTO campus_location (id, parent_id, level, name, status) VALUES ("
                    + id + ", NULL, 1, '" + name + "', 'ENABLED')");
        } else {
            jdbc.update("INSERT INTO campus_location (id, parent_id, level, name, status, created_at, updated_at) VALUES ("
                    + id + ", NULL, 1, '" + name + "', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        }
    }

    private void insertOrder(long id, Long campusId) {
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, priority, status, version, repair_round, created_at, updated_at) "
                + "VALUES (" + id + ", 'WX-20261201-" + id + "', 2001, 101, 1, 1, " + (campusId == null ? "NULL" : campusId)
                + ", '灯具不亮', 'NORMAL', 'PROCESSING', 3, 1, '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
    }

    @Test
    void sysAdminSeesAllCampusesIncludingUnassigned() {
        assertThat(maintenanceQueryService.listRecords(10L, sysAdmin)).hasSize(1);
        assertThat(maintenanceQueryService.listRecords(20L, sysAdmin)).hasSize(1);
        assertThat(maintenanceQueryService.listRecords(30L, sysAdmin)).hasSize(1);
        assertThat(inventoryQueryService.cost(30L, sysAdmin)).isNotNull();
    }

    @Test
    void logisticsAdminSeesOnlyGrantedCampus() {
        assertThat(maintenanceQueryService.listRecords(10L, logisticsScoped)).hasSize(1);
        assertThat(inventoryQueryService.cost(10L, logisticsScoped)).isNotNull();
    }

    @Test
    void logisticsAdminRejectedForCrossCampusOrder() {
        assertThatThrownBy(() -> maintenanceQueryService.listRecords(20L, logisticsScoped))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(404);
        assertThatThrownBy(() -> inventoryQueryService.cost(20L, logisticsScoped))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(404);
    }

    @Test
    void logisticsAdminWithoutGrantRejectedEverywhere() {
        assertThatThrownBy(() -> maintenanceQueryService.listRecords(10L, logisticsUnscoped))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(404);
        assertThatThrownBy(() -> inventoryQueryService.cost(10L, logisticsUnscoped))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(404);
    }

    @Test
    void logisticsAdminRejectedWhenOrderCampusIsNull() {
        // 历史工单未持久化校区：不做地点树推断，直接拒绝后勤管理员访问
        assertThatThrownBy(() -> maintenanceQueryService.listRecords(30L, logisticsScoped))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo(404);
    }

    @Test
    void reporterAndWorkerAccessUnaffectedByCampusScope() {
        // 非管理员角色不走校区校验：报修人本人与指派维修员仍可访问跨校区/无校区工单
        assertThat(maintenanceQueryService.listRecords(20L, reporter)).hasSize(1);
        assertThat(maintenanceQueryService.listRecords(30L, worker101)).hasSize(1);
        assertThat(inventoryQueryService.cost(30L, reporter)).isNotNull();
    }
}
