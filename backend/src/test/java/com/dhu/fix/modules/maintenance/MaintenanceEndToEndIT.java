package com.dhu.fix.modules.maintenance;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.dto.CompleteRepairDTO;
import com.dhu.fix.modules.maintenance.dto.DeclineOrderDTO;
import com.dhu.fix.modules.maintenance.dto.RepairProgressDTO;
import com.dhu.fix.modules.maintenance.service.MaintenanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M3 维修主流程端到端集成测试：与真实的 M2 工单状态机联跑（不 mock）。
 * <p>
 * 此前 MaintenanceServiceImplTest 用 mock 的 WorkOrderService 验证 M3 的调用契约，
 * 本类验证合并后真实的 M2 实现：
 * - 接单后工单真实推进到 PROCESSING 并追加 order_flow，版本递增
 * - 维修过程登记与完成提交在真实状态机上闭环，工单进入 TO_ACCEPT
 * - 未结算领用拦截完成、结算后放行（真实 isSettled 与状态机组合）
 * - 版本号失配被拒绝且工单不变
 * - 拒单后工单回到 TO_ASSIGN 并释放维修人员（M2 写入语义）
 */
@SpringBootTest
@ActiveProfiles("test")
class MaintenanceEndToEndIT {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MaintenanceService maintenanceService;

    private final Actor worker101 = new Actor(2001L, Set.of(RoleCodes.WORKER), false);

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM stock_record");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM material");
        jdbc.update("DELETE FROM material_category");

        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty) VALUES (101, 2001, TRUE)");
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty) VALUES (102, 2002, TRUE)");
        // version=3：后续所有 expectedVersion 断言都以它为起点
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, title, priority, status, version, repair_round) "
                + "VALUES (10, 'WX-20261201-1', 2001, 101, 1, 1, '水管漏水', 'NORMAL', 'ASSIGNED', 3, 1)");
    }

    @Test
    void acceptReallyFlipsOrderAndWritesFlow() {
        var snapshot = maintenanceService.accept(10L, new AcceptOrderDTO(3L), worker101);

        assertThat(snapshot.status()).isEqualTo("PROCESSING");
        assertThat(snapshot.version()).isEqualTo(4L);

        Map<String, Object> order = jdbc.queryForMap("SELECT status, version, worker_id, repair_round FROM repair_order WHERE id = 10");
        assertThat(order.get("STATUS")).isEqualTo("PROCESSING");
        assertThat(order.get("VERSION")).isEqualTo(4L);
        assertThat(order.get("WORKER_ID")).isEqualTo(101L);
        assertThat(order.get("REPAIR_ROUND")).isEqualTo(1);

        // M2 真实写入的流转记录：这是跨模块集成生效的直接证据
        Map<String, Object> flow = jdbc.queryForMap(
                "SELECT action, from_status, to_status, old_worker_id, new_worker_id, actor_user_id FROM order_flow WHERE order_id = 10");
        assertThat(flow.get("ACTION")).isEqualTo("ACCEPT");
        assertThat(flow.get("FROM_STATUS")).isEqualTo("ASSIGNED");
        assertThat(flow.get("TO_STATUS")).isEqualTo("PROCESSING");
        assertThat(flow.get("OLD_WORKER_ID")).isEqualTo(101L);
        assertThat(flow.get("NEW_WORKER_ID")).isEqualTo(101L);
        assertThat(flow.get("ACTOR_USER_ID")).isEqualTo(2001L);

        // M3 在接单成功后创建本轮维修记录
        Map<String, Object> record = jdbc.queryForMap(
                "SELECT repair_round, worker_id, progress FROM repair_record WHERE order_id = 10");
        assertThat(record.get("REPAIR_ROUND")).isEqualTo(1);
        assertThat(record.get("WORKER_ID")).isEqualTo(101L);
        assertThat(record.get("PROGRESS")).isEqualTo("INSPECTING");
    }

    @Test
    void fullFlowAcceptProgressCompleteEndsInToAccept() {
        maintenanceService.accept(10L, new AcceptOrderDTO(3L), worker101);
        maintenanceService.saveProgress(10L,
                new RepairProgressDTO(4L, "PROCESSING", "阀门老化", "更换阀门", null), worker101);
        var snapshot = maintenanceService.complete(10L, new CompleteRepairDTO(4L, null), worker101);

        assertThat(snapshot.status()).isEqualTo("TO_ACCEPT");
        assertThat(snapshot.version()).isEqualTo(5L);

        Map<String, Object> order = jdbc.queryForMap("SELECT status, version FROM repair_order WHERE id = 10");
        assertThat(order.get("STATUS")).isEqualTo("TO_ACCEPT");
        assertThat(order.get("VERSION")).isEqualTo(5L);

        Map<String, Object> record = jdbc.queryForMap(
                "SELECT progress, diagnosis, measures, finished_at FROM repair_record WHERE order_id = 10");
        assertThat(record.get("PROGRESS")).isEqualTo("PROCESSING");
        assertThat(record.get("DIAGNOSIS")).isEqualTo("阀门老化");
        assertThat(record.get("MEASURES")).isEqualTo("更换阀门");
        assertThat(record.get("FINISHED_AT")).isNotNull();

        // 两次状态流转都经 M2 写入 order_flow
        List<String> actions = jdbc.queryForList(
                "SELECT action FROM order_flow WHERE order_id = 10 ORDER BY id", String.class);
        assertThat(actions).containsExactly("ACCEPT", "COMPLETE_REPAIR");
    }

    @Test
    void completeBlockedByUnsettledRequestAndPassesAfterSettled() {
        maintenanceService.accept(10L, new AcceptOrderDTO(3L), worker101);
        maintenanceService.saveProgress(10L,
                new RepairProgressDTO(4L, "PROCESSING", "阀门老化", "更换阀门", null), worker101);

        Long recordId = jdbc.queryForObject(
                "SELECT id FROM repair_record WHERE order_id = 10 AND repair_round = 1", Long.class);
        // 挂一条 PENDING 领用单（未结算），完成应被拦截
        jdbc.update("INSERT INTO material_request (id, repair_record_id, requester_id, status) VALUES (1, ?, 2001, 'PENDING')", recordId);
        jdbc.update("INSERT INTO material_request_detail (id, request_id, material_id, quantity, returned_qty, consumed_qty) "
                + "VALUES (11, 1, 2, 1.00, 0.00, 0.00)");

        assertThatThrownBy(() -> maintenanceService.complete(10L, new CompleteRepairDTO(4L, null), worker101))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT status FROM repair_order WHERE id = 10", String.class))
                .isEqualTo("PROCESSING");

        // 结算（领用单进入 ISSUED）后放行
        jdbc.update("UPDATE material_request SET status = 'ISSUED' WHERE id = 1");
        var snapshot = maintenanceService.complete(10L, new CompleteRepairDTO(4L, null), worker101);
        assertThat(snapshot.status()).isEqualTo("TO_ACCEPT");
    }

    @Test
    void staleVersionIsRejectedAndOrderUnchanged() {
        maintenanceService.accept(10L, new AcceptOrderDTO(3L), worker101); // 版本推进到 4

        // 用旧版本号提交完成：先被 M3 的 requireVersion 拦截
        assertThatThrownBy(() -> maintenanceService.complete(10L, new CompleteRepairDTO(3L, null), worker101))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        Map<String, Object> order = jdbc.queryForMap("SELECT status, version FROM repair_order WHERE id = 10");
        assertThat(order.get("STATUS")).isEqualTo("PROCESSING");
        assertThat(order.get("VERSION")).isEqualTo(4L);
    }

    @Test
    void declineReleasesWorkerAndReturnsToToAssign() {
        var snapshot = maintenanceService.decline(10L, new DeclineOrderDTO(3L, "缺配件"), worker101);

        assertThat(snapshot.status()).isEqualTo("TO_ASSIGN");
        assertThat(snapshot.version()).isEqualTo(4L);

        Map<String, Object> order = jdbc.queryForMap("SELECT status, version, worker_id FROM repair_order WHERE id = 10");
        assertThat(order.get("STATUS")).isEqualTo("TO_ASSIGN");
        assertThat(order.get("VERSION")).isEqualTo(4L);
        // M2 的拒单语义：清空维修人员，释放回调度池
        assertThat(order.get("WORKER_ID")).isNull();

        Map<String, Object> flow = jdbc.queryForMap(
                "SELECT action, from_status, to_status, old_worker_id, new_worker_id, reason FROM order_flow WHERE order_id = 10");
        assertThat(flow.get("ACTION")).isEqualTo("DECLINE");
        assertThat(flow.get("FROM_STATUS")).isEqualTo("ASSIGNED");
        assertThat(flow.get("TO_STATUS")).isEqualTo("TO_ASSIGN");
        assertThat(flow.get("OLD_WORKER_ID")).isEqualTo(101L);
        assertThat(flow.get("NEW_WORKER_ID")).isNull();
        assertThat(flow.get("REASON")).isEqualTo("缺配件");
    }
}
