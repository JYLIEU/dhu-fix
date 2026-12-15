package com.dhu.fix.modules.maintenance;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.dto.CompleteRepairDTO;
import com.dhu.fix.modules.maintenance.service.MaintenanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import com.dhu.fix.modules.stub.M3ActiveProfilesResolver;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 维修权限与前置守卫集成测试（对应设计文档 M3-01 / M3-02 / 测试目标 MaintenancePermissionIT）。
 * <p>
 * 所有断言都落在调用 M2 工单服务之前的校验路径上，因此不依赖 M2 的 transition 实现
 * （当前 M2 未接入时返回 503，不影响本测试覆盖的拒绝分支）。
 * 验证：仅指派维修员可操作、未绑定档案拒绝、未结算领用不可完成、完成前必填原因与措施。
 */
@SpringBootTest
@ActiveProfiles(resolver = M3ActiveProfilesResolver.class)
class MaintenancePermissionIT {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MaintenanceService maintenanceService;
    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    /**
     * M1 的 DispatchWorkerDirectoryAdapter 通过 sys_user/sys_role 校验账号。
     * H2 测试 schema 里没有这些表，由本方法按方言补齐；MySQL 上迁移脚本已建好，直接跳过。
     */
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
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS base_location_id BIGINT");
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS created_at TIMESTAMP(3)");
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP(3)");
    }

    // worker_profile: user_id 2001 -> worker 101, user_id 2002 -> worker 102
    private final Actor worker101 = new Actor(2001L, Set.of(RoleCodes.WORKER), false);
    private final Actor worker102 = new Actor(2002L, Set.of(RoleCodes.WORKER), false);
    private final Actor unbound = new Actor(9999L, Set.of(RoleCodes.WORKER), false);

    @BeforeEach
    void setUp() {
        prepareAuthSchema();
        jdbc.update("DELETE FROM stock_record");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM material");
        jdbc.update("DELETE FROM material_category");

        // M1 的账号校验需要的种子数据（2001/2002 对应下面的 worker_profile 档案）
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (2001, 'worker2001', 'x', '维修员2001', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (2002, 'worker2002', 'x', '维修员2002', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES (1, 'WORKER', '维修工')");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (2001, 1)");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (2002, 1)");

        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, capacity) VALUES (101, 2001, TRUE, 8)");
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, capacity) VALUES (102, 2002, TRUE, 8)");
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, title, priority, status, version, repair_round, created_at, updated_at) "
                + "VALUES (10, 'WX-20261201-1', 2001, 101, 1, 1, '水管漏水', 'NORMAL', 'ASSIGNED', 3, 1, '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
    }

    @Test
    void acceptRejectsOrderAssignedToAnotherWorker() {
        // 工单指派给 worker 101，当前账号是 worker 102：归属校验在调 M2 之前拒绝
        assertThatThrownBy(() -> maintenanceService.accept(10L, new AcceptOrderDTO(3L), worker102))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(404);
    }

    @Test
    void acceptRejectsUnboundWorkerAccount() {
        // actor.userId 在 worker_profile 无档案：不能解析为维修人员
        assertThatThrownBy(() -> maintenanceService.accept(10L, new AcceptOrderDTO(3L), unbound))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
    }

    @Test
    void getMyTaskRejectsUnassignedOrder() {
        assertThatThrownBy(() -> maintenanceService.getMyTask(10L, worker102))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(404);
    }

    @Test
    void completeRejectsUnsettledMaterialRequests() {
        toProcessingWithRecord();
        // 挂一条 PENDING 领用单（未结算），应阻止完成提交
        jdbc.update("INSERT INTO material_request (id, repair_record_id, requester_id, status) "
                + "VALUES (1, 5, 2001, 'PENDING')");

        assertThatThrownBy(() -> maintenanceService.complete(10L, new CompleteRepairDTO(3L, null, null, null), worker101))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }

    @Test
    void completeRejectsWhenDiagnosisOrMeasuresMissing() {
        toProcessingWithBlankRecord(); // 维修记录已接单但未填原因/措施，且无未结算领用单

        assertThatThrownBy(() -> maintenanceService.complete(10L, new CompleteRepairDTO(3L, null, null, null), worker101))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }

    /** 工单推进到 PROCESSING，并插入一条已填原因/措施的维修记录。 */
    private void toProcessingWithRecord() {
        jdbc.update("UPDATE repair_order SET status = 'PROCESSING' WHERE id = 10");
        jdbc.update("INSERT INTO repair_record (id, order_id, repair_round, worker_id, progress, diagnosis, measures, started_at) "
                + "VALUES (5, 10, 1, 101, 'PROCESSING', '阀门老化', '更换阀门', CURRENT_TIMESTAMP)");
    }

    /** 工单推进到 PROCESSING，维修记录的原因/措施留空。 */
    private void toProcessingWithBlankRecord() {
        jdbc.update("UPDATE repair_order SET status = 'PROCESSING' WHERE id = 10");
        jdbc.update("INSERT INTO repair_record (id, order_id, repair_round, worker_id, progress, diagnosis, measures, started_at) "
                + "VALUES (5, 10, 1, 101, 'PROCESSING', NULL, NULL, CURRENT_TIMESTAMP)");
    }
}
