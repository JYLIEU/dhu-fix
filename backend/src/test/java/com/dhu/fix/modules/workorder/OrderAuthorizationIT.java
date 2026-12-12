package com.dhu.fix.modules.workorder;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.dto.CreateOrderDTO;
import com.dhu.fix.modules.workorder.service.WorkOrderCommandService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 工单可见性与报修幂等验证：数据归属必须在服务端判断，重复提交不产生重复工单。
 */
@SpringBootTest(properties = "dhu-fix.m4.scheduling.enabled=false")
@ActiveProfiles("test")
class OrderAuthorizationIT {

    private static final Actor REPORTER = new Actor(1L, Set.of("REPORTER"), false);
    private static final Actor OTHER_REPORTER = new Actor(2L, Set.of("REPORTER"), false);
    private static final Actor ADMIN = new Actor(9L, Set.of("SYS_ADMIN"), false);

    @Autowired
    private WorkOrderCommandService commandService;

    @Autowired
    private WorkOrderQueryService queryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM order_flow");
        jdbcTemplate.update("DELETE FROM dispatch_record");
        jdbcTemplate.update("DELETE FROM order_attachment");
        jdbcTemplate.update("DELETE FROM repair_order");
    }

    @Test
    void reporterShouldOnlySeeOwnOrder() {
        OrderSnapshot created = commandService.create(newOrder("漏水"), REPORTER);

        assertEquals(created.id(), queryService.getDetail(created.id(), REPORTER).getId());

        BusinessException denied = assertThrows(BusinessException.class,
                () -> queryService.getDetail(created.id(), OTHER_REPORTER));
        assertEquals(404, denied.getCode());

        assertEquals(created.id(), queryService.getDetail(created.id(), ADMIN).getId());
    }

    @Test
    void duplicateRequestKeyShouldReturnSameOrder() {
        CreateOrderDTO dto = newOrder("空调不制冷");
        dto.setRequestKey("req-20261201-0001");

        OrderSnapshot first = commandService.create(dto, REPORTER);
        OrderSnapshot second = commandService.create(dto, REPORTER);

        assertEquals(first.id(), second.id());
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM repair_order WHERE reporter_id = 1", Integer.class);
        assertEquals(1, count);
    }

    @Test
    void createdOrderShouldStartInPendingReview() {
        OrderSnapshot created = commandService.create(newOrder("门锁损坏"), REPORTER);
        assertEquals("PENDING_REVIEW", created.status());
        assertEquals(0L, created.version());
        assertEquals(1, created.repairRound());
    }

    @Test
    void shouldFindSimilarOpenOrdersWithoutExposingReporter() {
        commandService.create(newOrder("三号楼204空调不制冷"), REPORTER);
        commandService.create(newOrder("三号楼204空调制冷效果差"), OTHER_REPORTER);

        var duplicates = queryService.findDuplicates("三号楼204空调不制冷", 1L, 1L, REPORTER);

        assertEquals(2, duplicates.size());
        assertEquals(1.0, duplicates.get(0).similarity());
        assertThrows(NoSuchMethodException.class,
                () -> duplicates.get(0).getClass().getMethod("reporterId"));
    }

    private static CreateOrderDTO newOrder(String title) {
        CreateOrderDTO dto = new CreateOrderDTO();
        dto.setTitle(title);
        dto.setDescription(title + "，请尽快处理");
        dto.setCategoryId(1L);
        dto.setLocationId(1L);
        dto.setPriority("NORMAL");
        return dto;
    }
}
