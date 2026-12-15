package com.dhu.fix.modules.maintenance;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.dto.CompleteRepairDTO;
import com.dhu.fix.modules.maintenance.dto.RepairProgressDTO;
import com.dhu.fix.modules.maintenance.service.MaintenanceService;
import com.dhu.fix.modules.stub.M3ActiveProfilesResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 转派后维修记录归属回归测试（对应 M4 最终验收第一项 P0，与 M2 契约对齐）。
 * <p>
 * M2 契约：管理员转派 {@code doTransfer} 与超时重派 {@code doReassign} 均递增
 * {@code repair_round}；A 的施工记录按旧轮次原样保留为历史，B 接单在新轮次建立
 * 归属自己的记录。本测试验证：
 * <ul>
 *   <li>契约正确时：转派（round+1、换维修员、回 ASSIGNED）后 B 接单、施工、完工，
 *       新轮次记录归属 B，A 的旧轮次记录原样保留；同一维修员重复接单幂等不受影响。</li>
 *   <li>违约防护：若轮次未递增（脏转派），B 接单/施工/完工均被 409 拒绝，
 *       不允许在 A 的记录上施工造成脏归属。</li>
 * </ul>
 */
@SpringBootTest(properties = "dhu-fix.files.enabled=false")
@ActiveProfiles(resolver = M3ActiveProfilesResolver.class)
class TransferOwnershipGuardIT {

    @Autowired
    private MaintenanceService maintenanceService;
    @Autowired
    private JdbcTemplate jdbc;
    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    private final Actor worker101 = new Actor(2001L, Set.of(RoleCodes.WORKER), false);
    private final Actor worker102 = new Actor(2002L, Set.of(RoleCodes.WORKER), false);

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
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS created_at TIMESTAMP(3)");
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP(3)");
    }

    @BeforeEach
    void setUp() {
        prepareAuthSchema();
        jdbc.update("DELETE FROM order_attachment");
        jdbc.update("DELETE FROM stock_record");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM material");
        jdbc.update("DELETE FROM material_category");
        jdbc.update("DELETE FROM file_metadata");

        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (2001, 'worker2001', 'x', '维修员A', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (2002, 'worker2002', 'x', '维修员B', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES (1, 'WORKER', '维修工')");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (2001, 1)");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (2002, 1)");

        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, capacity, active_count) VALUES (101, 2001, TRUE, 8, 0)");
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, capacity, active_count) VALUES (102, 2002, TRUE, 8, 0)");
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, title, priority, status, version, repair_round, created_at, updated_at) "
                + "VALUES (10, 'WX-20261201-9', 2001, 101, 1, 1, '水管漏水', 'NORMAL', 'ASSIGNED', 3, 1, '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
    }

    @Test
    void transferRecordsBelongToActualWorkerWhenRoundIncrements() {
        // A 接单并施工（第 1 轮）
        maintenanceService.accept(10L, new AcceptOrderDTO(version()), worker101);
        maintenanceService.saveProgress(10L,
                new RepairProgressDTO(version(), "PROCESSING", "密封圈老化", "更换密封圈", List.of()),
                worker101);

        // 同一维修员重复接单保持幂等，归属校验不影响正常幂等路径
        maintenanceService.accept(10L, new AcceptOrderDTO(version()), worker101);

        // 模拟 M2 管理员转派：换维修员、轮次递增、回到 ASSIGNED、version 前进
        jdbc.update("UPDATE repair_order SET status = 'ASSIGNED', worker_id = 102, repair_round = repair_round + 1, "
                + "version = version + 1 WHERE id = 10");

        // B 接单：在新轮次建立归属自己的记录
        maintenanceService.accept(10L, new AcceptOrderDTO(version()), worker102);
        maintenanceService.saveProgress(10L,
                new RepairProgressDTO(version(), "PROCESSING", "密封圈偏移", "重新紧固并打胶", List.of()),
                worker102);
        maintenanceService.complete(10L, new CompleteRepairDTO(version(), List.of(), null, null), worker102);

        // 新轮次记录归属 B 且已完工，子状态进入完工终态（供前端区分"维修施工中"与"已完工"）
        Map<String, Object> round2 = jdbc.queryForList(
                "SELECT repair_round AS R, worker_id AS W, progress AS P, finished_at AS F FROM repair_record "
                        + "WHERE order_id = 10 AND repair_round = 2").get(0);
        assertThat(round2.get("W")).isEqualTo(102L);
        assertThat(round2.get("P")).isEqualTo("COMPLETED");
        assertThat(round2.get("F")).isNotNull();

        // A 的旧轮次记录原样保留为历史（未完工）
        Map<String, Object> round1 = jdbc.queryForList(
                "SELECT repair_round AS R, worker_id AS W, finished_at AS F FROM repair_record "
                        + "WHERE order_id = 10 AND repair_round = 1").get(0);
        assertThat(round1.get("W")).isEqualTo(101L);
        assertThat(round1.get("F")).isNull();

        // 两轮记录共存，工单回到待验收
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM repair_record WHERE order_id = 10", Integer.class))
                .isEqualTo(2);
        assertThat(status()).isEqualTo("TO_ACCEPT");
        assertThat(round()).isEqualTo(2);
    }

    @Test
    void dirtyTransferWithoutRoundIncrementsIsRejected() {
        // A 接单并施工（第 1 轮）
        maintenanceService.accept(10L, new AcceptOrderDTO(version()), worker101);
        maintenanceService.saveProgress(10L,
                new RepairProgressDTO(version(), "PROCESSING", "密封圈老化", "更换密封圈", List.of()),
                worker101);

        // 脏转派：只换维修员，轮次未按契约递增（模拟 M2 违约场景）
        jdbc.update("UPDATE repair_order SET worker_id = 102 WHERE id = 10");

        // B 接单：状态为 PROCESSING，幂等分支发现当前轮次记录归属 A，直接拒绝
        assertThatThrownBy(() -> maintenanceService.accept(10L, new AcceptOrderDTO(version()), worker102))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("归属其他维修人员");

        // B 施工/完工同样被归属校验拦截，不允许在 A 的记录上继续写
        assertThatThrownBy(() -> maintenanceService.saveProgress(10L,
                new RepairProgressDTO(version(), "PROCESSING", "偏移", "重新紧固", List.of()), worker102))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("归属其他维修人员");
        assertThatThrownBy(() -> maintenanceService.complete(10L, new CompleteRepairDTO(version(), List.of(), null, null),
                worker102))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("归属其他维修人员");

        // 记录仍只有 A 的一行，归属未被污染
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT repair_round AS R, worker_id AS W FROM repair_record WHERE order_id = 10");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("R")).isEqualTo(1);
        assertThat(rows.get(0).get("W")).isEqualTo(101L);
    }

    private long version() {
        return jdbc.queryForObject("SELECT version FROM repair_order WHERE id = 10", Long.class);
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM repair_order WHERE id = 10", String.class);
    }

    private int round() {
        return jdbc.queryForObject("SELECT repair_round FROM repair_order WHERE id = 10", Integer.class);
    }
}
