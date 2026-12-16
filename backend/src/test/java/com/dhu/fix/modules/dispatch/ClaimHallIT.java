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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;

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
// 抢单大厅需要 M1 正式目录的账号-角色联查（sys_user/sys_role/sys_user_role），
// 沿用派单并发测试的 H2 扩展脚本补齐这些表；
// 用随机库名隔离，避免扩展脚本建的精简 sys_user 污染共享默认库的其他 IT。
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:claim_hall_${random.uuid};MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000"
})
@Sql(scripts = "classpath:assignment-directory-h2.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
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
        // 抢单大厅现在需要解析当前工人在目录中的档案与剩余容量，
        // 为 WORKER（用户 2）准备一条在岗且有剩余容量的档案，
        // 并补齐技能（类别 1）与服务区域（位置 1）关系，使其对测试工单具备抢单资格。
        jdbcTemplate.update("DELETE FROM worker_skill WHERE worker_id IN (SELECT id FROM worker_profile WHERE user_id = 2)");
        jdbcTemplate.update("DELETE FROM worker_area WHERE worker_id IN (SELECT id FROM worker_profile WHERE user_id = 2)");
        jdbcTemplate.update("DELETE FROM worker_profile WHERE user_id = 2");
        jdbcTemplate.update("""
                INSERT INTO worker_profile (user_id, on_duty, capacity, active_count)
                VALUES (2, TRUE, 5, 0)
                """);
        Long workerId = jdbcTemplate.queryForObject(
                "SELECT id FROM worker_profile WHERE user_id = 2", Long.class);
        jdbcTemplate.update("INSERT INTO worker_skill (worker_id, category_id, proficiency) VALUES (?, 1, 90)", workerId);
        jdbcTemplate.update("INSERT INTO worker_area (worker_id, location_id) VALUES (?, 1)", workerId);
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
    void claimHallShouldOnlyListOrdersMatchingWorkerSkillAndArea() {
        // 类别 2 与位置 4 都真实存在，但维修员既未掌握该技能、服务区域也不覆盖该位置。
        jdbcTemplate.update("INSERT INTO fault_category (id, name, status) VALUES (2, 'Electrical', 'ENABLED')");
        jdbcTemplate.update("INSERT INTO campus_location (id, parent_id, level, name, status) VALUES (4, 2, 3, 'Room2', 'ENABLED')");
        long matchingId = createOrder("技能区域匹配工单", "NORMAL");
        long wrongCategoryId = createOrderWithCategoryAndLocation("类别不匹配工单", "NORMAL", 2L, 1L);
        long wrongLocationId = createOrderWithCategoryAndLocation("区域不匹配工单", "NORMAL", 1L, 4L);
        markToAssign(matchingId);
        markToAssign(wrongCategoryId);
        markToAssign(wrongLocationId);

        List<ClaimableOrderView> claimable = dispatchService.listClaimable(WORKER);

        assertEquals(1, claimable.size(), "大厅只应展示维修员技能与服务区域都覆盖的工单");
        assertEquals(matchingId, claimable.get(0).getId());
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
        return createOrderWithCategoryAndLocation(title, priority, 1L, 1L);
    }

    private long createOrderWithCategoryAndLocation(String title, String priority,
                                                    long categoryId, long locationId) {
        CreateOrderDTO dto = new CreateOrderDTO();
        dto.setTitle(title);
        dto.setDescription(title + "，请尽快处理");
        dto.setCategoryId(categoryId);
        dto.setLocationId(locationId);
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
