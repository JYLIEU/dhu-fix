package com.dhu.fix.modules.dispatch;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.contracts.DispatchService;
import com.dhu.fix.modules.dispatch.vo.ClaimableOrderView;
import com.dhu.fix.modules.dispatch.vo.DispatchRecordView;
import com.dhu.fix.modules.workorder.dto.CreateOrderDTO;
import com.dhu.fix.modules.workorder.service.WorkOrderCommandService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 抢单大厅与派单评分明细接口验证：权限、可见范围、排序与脱敏。
 */
@SpringBootTest(properties = "dhu-fix.m4.scheduling.enabled=false")
@ActiveProfiles("test")
class ClaimHallIT {

    private static final Actor REPORTER = new Actor(1L, Set.of("REPORTER"), false);
    private static final Actor WORKER = new Actor(2L, Set.of("WORKER"), false);
    private static final Actor ADMIN = new Actor(9L, Set.of("SYS_ADMIN"), false);

    @Autowired
    private WorkOrderCommandService commandService;

    @Autowired
    private DispatchService dispatchService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM dispatch_record");
        jdbcTemplate.update("DELETE FROM dispatch_command");
        jdbcTemplate.update("DELETE FROM order_flow");
        jdbcTemplate.update("DELETE FROM order_attachment");
        jdbcTemplate.update("DELETE FROM repair_order");
    }

    @Test
    void workerShouldSeeOnlyToAssignOrders() {
        long pendingId = createOrder("待审核工单", "NORMAL");
        long claimableId = createOrder("待派单工单", "NORMAL");
        markToAssign(claimableId);

        List<ClaimableOrderView> claimable = dispatchService.listClaimable(WORKER);

        assertEquals(1, claimable.size());
        assertEquals(claimableId, claimable.get(0).getId());
        assertFalse(claimable.stream().anyMatch(item -> item.getId() == pendingId));
        assertTrue(claimable.get(0).getVersion() >= 1L);
    }

    @Test
    void claimHallShouldSortByPriorityThenCreatedAt() {
        long normalId = createOrder("普通工单", "NORMAL");
        long urgentId = createOrder("特急工单", "URGENT");
        markToAssign(normalId);
        markToAssign(urgentId);

        List<ClaimableOrderView> claimable = dispatchService.listClaimable(WORKER);

        assertEquals(2, claimable.size());
        assertEquals(urgentId, claimable.get(0).getId(), "特急工单应排在普通工单之前");
        assertEquals("URGENT", claimable.get(0).getPriority());
    }

    @Test
    void claimHallShouldRejectNonWorker() {
        BusinessException denied = assertThrows(BusinessException.class,
                () -> dispatchService.listClaimable(REPORTER));
        assertEquals(403, denied.getCode());
    }

    @Test
    void claimHallItemShouldNotExposeReporter() {
        long orderId = createOrder("空调不制冷", "NORMAL");
        markToAssign(orderId);

        ClaimableOrderView item = dispatchService.listClaimable(WORKER).get(0);

        assertThrows(NoSuchMethodException.class,
                () -> item.getClass().getMethod("getReporterId"));
        assertThrows(NoSuchMethodException.class,
                () -> item.getClass().getMethod("getDescription"));
    }

    @Test
    void adminShouldReadDispatchScoreDetail() {
        long orderId = createOrder("评分明细验证", "HIGH");
        markToAssign(orderId);
        insertRecord(orderId);

        List<DispatchRecordView> records = dispatchService.listRecords(orderId, ADMIN);

        assertEquals(1, records.size());
        assertEquals("WEIGHTED", records.get(0).getStrategy());
        assertNotNull(records.get(0).getScoreDetail());
        assertTrue(records.get(0).getScoreDetail().contains("88.50"),
                "评分明细应保留逐人总分");

        BusinessException denied = assertThrows(BusinessException.class,
                () -> dispatchService.listRecords(orderId, WORKER));
        assertEquals(403, denied.getCode());
    }

    private long createOrder(String title, String priority) {
        CreateOrderDTO dto = new CreateOrderDTO();
        dto.setTitle(title);
        dto.setDescription(title + "，请尽快处理");
        dto.setCategoryId(1L);
        dto.setLocationId(1L);
        dto.setPriority(priority);
        OrderSnapshot created = commandService.create(dto, REPORTER);
        return created.id();
    }

    private void markToAssign(long orderId) {
        jdbcTemplate.update("UPDATE repair_order SET status = 'TO_ASSIGN', version = version + 1 WHERE id = ?", orderId);
    }

    private void insertRecord(long orderId) {
        jdbcTemplate.update("""
                        INSERT INTO dispatch_record
                            (order_id, request_id, dispatch_mode, strategy, weights_version,
                             candidate_count, worker_id, score_detail, outcome, operator_user_id, created_at)
                        VALUES (?, ?, 'AUTO', 'WEIGHTED', 'v1', 3, 1,
                                '1=88.50(90.00/100.00/95.00/90.00); 2=70.10(40.00/100.00/80.00/85.00)',
                                'ASSIGNED', 9, CURRENT_TIMESTAMP)
                        """,
                orderId, "AUTO-" + orderId);
    }
}
