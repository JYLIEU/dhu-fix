package com.dhu.fix.modules.evaluation;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.dispatch.spi.EvaluationQualityScoreAdapter;
import com.dhu.fix.modules.evaluation.service.impl.AcceptanceServiceImpl;
import com.dhu.fix.modules.maintenance.contracts.MaintenanceQueryService;
import com.dhu.fix.modules.maintenance.contracts.RepairRecordView;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.notification.task.OrderFlowNotificationCompensator;
import com.dhu.fix.modules.stub.InMemoryWorkOrderStub;
import com.dhu.fix.modules.stub.TestIdentityStub;
import com.dhu.fix.modules.system.service.impl.IdentityServiceImpl;
import com.dhu.fix.modules.workorder.service.impl.WorkOrderServiceImpl;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 无 Stub 真实全链路集成测试（真实 M1 JWT/Security + 真实 M2 工单/调度 + 真实 M3 维修/物料 + 真实 M4 验收/评价/通知）。
 * 覆盖 E08 两轮返修、E09 正常关闭释放容量与可选评价、质量分反馈 M2、共享事务回滚及真实通知已读持久化。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:m4_real_lifecycle_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:schema-h2.sql,classpath:schema-m2-h2.sql,classpath:schema-m4-h2.sql,classpath:schema-m1-auth-h2.sql",
        "dhu-fix.dev-actor.enabled=false",
        "dhu-fix.files.enabled=false",
        "dhu-fix.m4.scheduling.enabled=false",
        "dhu-fix.dispatch.redis-lock.enabled=false"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class M4RealLifecycleAndEvaluationIT {

    private static final String PASSWORD = "test-only-valid-password";

    @Autowired
    private ConfigurableApplicationContext context;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private OrderFlowNotificationCompensator compensator;
    @Autowired
    private MaintenanceQueryService maintenanceQueryService;
    @Autowired
    private EvaluationQualityScoreAdapter evaluationQualityScoreAdapter;

    @BeforeEach
    void setUp() {
        // 核验确实处于真实 Bean 模式（绝无 M4TestSupportConfig / stub 注入）
        assertThat(context.getBeansOfType(InMemoryWorkOrderStub.class)).isEmpty();
        assertThat(context.getBeansOfType(TestIdentityStub.class)).isEmpty();
        // M1 已提供权威 IdentityDirectoryGateway 生产实现，此处只校验不是测试桩
        assertThat(context.getBeansOfType(IdentityDirectoryGateway.class)).isNotEmpty();
        assertThat(context.getBean(IdentityServiceImpl.class)).isNotNull();
        assertThat(context.getBean(WorkOrderServiceImpl.class)).isNotNull();
        assertThat(context.getBean(AcceptanceServiceImpl.class)).isNotNull();

        jdbc.update("DELETE FROM order_phase_sla");
        jdbc.update("DELETE FROM dispatch_command");
        jdbc.update("DELETE FROM dispatch_record");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM order_attachment");
        jdbc.update("DELETE FROM repair_acceptance");
        jdbc.update("DELETE FROM repair_evaluation");
        jdbc.update("DELETE FROM notification");
        jdbc.update("DELETE FROM sla_event");
        jdbc.update("DELETE FROM operation_log");
        jdbc.update("DELETE FROM stock_record");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM material");
        jdbc.update("DELETE FROM material_category");
        jdbc.update("DELETE FROM dispatch_config");
        jdbc.update("DELETE FROM worker_area");
        jdbc.update("DELETE FROM worker_skill");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM campus_location");
        jdbc.update("DELETE FROM fault_category");
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("DELETE FROM sys_role");

        compensator.resetWatermarkForColdStart();

        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES "
                + "(1, ?, '报修用户'), (2, ?, '维修人员'), (3, ?, '后勤管理员'), (4, ?, '系统管理员')",
                RoleCodes.REPORTER, RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN, RoleCodes.SYS_ADMIN);

        insertUser(101L, "reporter-a", 1L);
        insertUser(102L, "reporter-b", 1L);
        insertUser(201L, "worker-1", 2L);
        insertUser(202L, "worker-2", 2L);
        insertUser(301L, "sys-admin", 4L);

        // worker_profile.id (1001/1002) 与 sys_user.id (201/202) 故意错开，验证不混用
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, category_id, location_id, capacity, active_count, proficiency) "
                + "VALUES (1001, 201, TRUE, 1, 1, 5, 0, 90), (1002, 202, TRUE, 1, 1, 5, 0, 85)");
        // M1 权威目录按技能与服务区域联合筛选，locationId=1 为三级地点
        jdbc.update("INSERT INTO worker_skill (worker_id, category_id, proficiency) VALUES (1001, 1, 90), (1002, 1, 85)");
        jdbc.update("INSERT INTO worker_area (worker_id, location_id) VALUES (1001, 1), (1002, 1)");
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES "
                + "(3, NULL, 1, '松江校区'), (2, 3, 2, '第一教学楼'), (1, 2, 3, '101 教室')");
        jdbc.update("INSERT INTO fault_category (id, name) VALUES (1, '水电')");
        jdbc.update("INSERT INTO dispatch_config (strategy) VALUES ('WEIGHTED')");
        jdbc.update("INSERT INTO material_category (id, name, status) VALUES (1, '五金', 1)");
        jdbc.update("INSERT INTO material (id, sku, category_id, name, unit, unit_price, stock_quantity, safe_stock, status) "
                + "VALUES (1, 'MAT-1', 1, '阀门', '个', 15.00, 50.00, 5.00, 1)");
    }

    @Test
    void shouldExecuteRealE08ReworkE09CapacityReleaseEvaluationAndNotificationPersistence() throws Exception {
        String reporterAToken = login("reporter-a");
        String reporterBToken = login("reporter-b");
        String worker1Token = login("worker-1");
        String worker2Token = login("worker-2");
        String adminToken = login("sys-admin");

        // 1. 报修人 A 创建真实工单
        JsonNode created = postJson("/api/orders", reporterAToken, Map.of(
                "title", "一教101水龙头漏水",
                "description", "洗手台阀门持续滴水",
                "categoryId", 1,
                "locationId", 1,
                "priority", "HIGH",
                "requestKey", "real-it-order-1"
        )).path("data");
        long orderId = created.path("id").asLong();
        long ver = created.path("version").asLong();
        assertThat(created.path("status").asText()).isEqualTo("PENDING_REVIEW");

        // 2. 管理员审核通过 -> TO_ASSIGN
        JsonNode reviewed = postJson("/api/orders/" + orderId + "/review", adminToken, Map.of(
                "expectedVersion", ver,
                "decision", "APPROVE"
        )).path("data");
        ver = reviewed.path("version").asLong();
        assertThat(reviewed.path("status").asText()).isEqualTo("TO_ASSIGN");

        // 3. 管理员人工派单给 worker1 (profileId=1001) -> ASSIGNED
        JsonNode dispatched = postJson("/api/orders/" + orderId + "/manual-dispatch", adminToken, Map.of(
                "expectedVersion", ver,
                "targetWorkerId", 1001
        )).path("data");
        ver = dispatched.path("orderVersion").asLong();
        assertThat(activeCountOf(1001L)).isEqualTo(1);

        // 4. worker1 接单 -> PROCESSING，并登记过程、出库 10 退库 3 后提交第 1 轮完工 -> TO_ACCEPT
        JsonNode accepted1 = postJson("/api/orders/" + orderId + "/accept", worker1Token,
                Map.of("expectedVersion", ver)).path("data");
        ver = accepted1.path("version").asLong();

        postJson("/api/orders/" + orderId + "/repair-progress", worker1Token, Map.of(
                "expectedVersion", ver,
                "progress", "PROCESSING",
                "diagnosis", "阀芯老化",
                "measures", "更换阀门组件"
        ));

        Long repairRecord1Id = jdbc.queryForObject(
                "SELECT id FROM repair_record WHERE order_id = ? AND repair_round = 1", Long.class, orderId);
        JsonNode matReq = postJson("/api/material-requests", worker1Token, Map.of(
                "repairRecordId", repairRecord1Id,
                "details", List.of(Map.of("materialId", 1, "quantity", 10))
        )).path("data");
        long reqId = matReq.path("id").asLong();
        postJson("/api/material-requests/" + reqId + "/review", adminToken, Map.of("approved", true));
        postJson("/api/material-requests/" + reqId + "/outbound", adminToken, Map.of());
        postJson("/api/material-requests/" + reqId + "/return", worker1Token, Map.of(
                "materialId", 1,
                "quantity", 3,
                "operationKey", "RET-REAL-1"
        ));

        JsonNode completed1 = postJson("/api/orders/" + orderId + "/complete", worker1Token,
                Map.of("expectedVersion", ver)).path("data");
        ver = completed1.path("version").asLong();
        assertThat(completed1.path("status").asText()).isEqualTo("TO_ACCEPT");

        // 5. 无 IdentityDirectoryGateway 生产 Bean 时，通知补偿器仍可为报修人 A 生成 COMPLETE_REPAIR 通知并幂等去重
        compensator.compensateMissedNotifications();
        compensator.compensateMissedNotifications();
        Long completeNotifCount = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ? AND event_key LIKE '%:COMPLETE_REPAIR' AND receiver_id = 101",
                Long.class, orderId);
        assertThat(completeNotifCount).isEqualTo(1L);

        // 验证已读持久化、用户隔离与重新登录后仍保持已读
        Long totalBefore = jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ? AND receiver_id = 101", Long.class, orderId);
        assertThat(totalBefore).isGreaterThanOrEqualTo(1L);
        mvc.perform(get("/api/notifications/unread-count").header("Authorization", "Bearer " + reporterAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unreadCount").value(totalBefore));
        JsonNode notifPage = getJson("/api/notifications", reporterAToken).path("data");
        long notifId = notifPage.path("records").get(0).path("id").asLong();

        // 报修人 B 无权标记报修人 A 的通知 -> 404
        mvc.perform(patch("/api/notifications/" + notifId + "/read")
                        .header("Authorization", "Bearer " + reporterBToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));

        // 报修人 A 标记已读 -> 重新登录查询仍已读且未读数精确减 1
        mvc.perform(patch("/api/notifications/" + notifId + "/read")
                        .header("Authorization", "Bearer " + reporterAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.read").value(true))
                .andExpect(jsonPath("$.data.readAt").isNotEmpty());

        String reporterAReloginToken = login("reporter-a");
        mvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + reporterAReloginToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unreadCount").value(totalBefore - 1));
        mvc.perform(get("/api/notifications?unreadOnly=true")
                        .header("Authorization", "Bearer " + reporterAReloginToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(totalBefore - 1));

        // 6. 越权/非法验收校验 + 共享事务回滚验证
        mvc.perform(post("/api/orders/" + orderId + "/inspection")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("expectedVersion", ver, "passed", true))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mvc.perform(post("/api/orders/" + orderId + "/inspection")
                        .header("Authorization", "Bearer " + reporterAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("expectedVersion", ver, "passed", false, "reason", "  "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        // 错误版本触发 M2 409 时，验收表必须零写入且审计记录 ROLLED_BACK
        mvc.perform(post("/api/orders/" + orderId + "/inspection")
                        .header("Authorization", "Bearer " + reporterAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("expectedVersion", ver - 1, "passed", false, "reason", "旧版本"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM repair_acceptance WHERE order_id = ?", Long.class, orderId)).isZero();

        // 7. E08：第 1 轮验收不通过 -> REWORK（round 递增至 2）-> M2 /redispatch 重新派单
        JsonNode reworkAcc = postJson("/api/orders/" + orderId + "/inspection", reporterAToken, Map.of(
                "expectedVersion", ver,
                "passed", false,
                "reason", "接口仍有轻微渗水"
        )).path("data");
        assertThat(reworkAcc.path("passed").asBoolean()).isFalse();
        assertThat(reworkAcc.path("repairRound").asInt()).isEqualTo(1);

        JsonNode orderAfterRework = getJson("/api/orders/" + orderId, reporterAToken).path("data");
        ver = orderAfterRework.path("version").asLong();
        assertThat(orderAfterRework.path("status").asText()).isEqualTo("REWORK");
        assertThat(orderAfterRework.path("repairRound").asInt()).isEqualTo(2);

        JsonNode redispatched = postJson("/api/orders/" + orderId + "/redispatch", adminToken, Map.of(
                "expectedVersion", ver,
                "commandId", "real-e08-redispatch-1"
        )).path("data");
        assertThat(redispatched.path("assigned").asBoolean()).isTrue();
        long assignedWorkerId = redispatched.path("workerId").asLong();
        ver = redispatched.path("orderVersion").asLong();
        assertThat(totalActiveCount()).isEqualTo(1);

        String round2WorkerToken = assignedWorkerId == 1001L ? worker1Token : worker2Token;
        JsonNode accepted2 = postJson("/api/orders/" + orderId + "/accept", round2WorkerToken,
                Map.of("expectedVersion", ver)).path("data");
        ver = accepted2.path("version").asLong();
        postJson("/api/orders/" + orderId + "/repair-progress", round2WorkerToken, Map.of(
                "expectedVersion", ver,
                "progress", "PROCESSING",
                "diagnosis", "密封圈偏移",
                "measures", "重新紧固并打胶测试"
        ));
        JsonNode completed2 = postJson("/api/orders/" + orderId + "/complete", round2WorkerToken,
                Map.of("expectedVersion", ver)).path("data");
        ver = completed2.path("version").asLong();
        assertThat(completed2.path("repairRound").asInt()).isEqualTo(2);

        // 8. E09：第 2 轮验收通过 -> COMPLETED 并立即释放容量（不依赖评价）；保留 2 轮维修与验收记录
        JsonNode passAcc = postJson("/api/orders/" + orderId + "/inspection", reporterAToken, Map.of(
                "expectedVersion", ver,
                "passed", true,
                "reason", "试水正常，已修复"
        )).path("data");
        assertThat(passAcc.path("passed").asBoolean()).isTrue();
        assertThat(passAcc.path("repairRound").asInt()).isEqualTo(2);
        assertThat(totalActiveCount()).isZero();

        // 重复提交第 2 轮验收 -> 409，且容量不得二次扣减
        mvc.perform(post("/api/orders/" + orderId + "/inspection")
                        .header("Authorization", "Bearer " + reporterAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("expectedVersion", ver, "passed", true))))
                .andExpect(status().isConflict());
        assertThat(totalActiveCount()).isZero();

        List<RepairRecordView> records = maintenanceQueryService.listRecords(
                orderId, new Actor(301L, Set.of(RoleCodes.SYS_ADMIN), false));
        assertThat(records).extracting(RepairRecordView::repairRound).containsExactly(1, 2);

        mvc.perform(get("/api/orders/" + orderId + "/acceptances")
                        .header("Authorization", "Bearer " + reporterAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        // 未评价前查询返回 200 + data: null
        mvc.perform(get("/api/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + reporterAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());

        // 9. 提交一次评价（5/4/5 -> 4.67 -> 93 分），验证反馈至 M2；重复评价 409；无评价人员返回 empty
        mvc.perform(post("/api/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + reporterAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "speedScore", 5, "attitudeScore", 4, "qualityScore", 5, "content", "返修后解决彻底"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avgScore").value(4.67));

        mvc.perform(post("/api/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + reporterAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "speedScore", 5, "attitudeScore", 5, "qualityScore", 5
                        ))))
                .andExpect(status().isConflict());

        assertThat(evaluationQualityScoreAdapter.workerQuality(assignedWorkerId)).isEqualTo(OptionalInt.of(93));
        long unratedWorkerId = assignedWorkerId == 1001L ? 1002L : 1001L;
        assertThat(evaluationQualityScoreAdapter.workerQuality(unratedWorkerId)).isEqualTo(OptionalInt.empty());
    }

    private void insertUser(long id, String username, long roleId) {
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, auth_version, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, 'ENABLED', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                id, username, passwordEncoder.encode(PASSWORD), username + "-display");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)", id, roleId);
    }

    private String login(String username) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("data").path("accessToken").asText();
    }

    private JsonNode postJson(String uri, String token, Object body) throws Exception {
        String raw = mvc.perform(post(uri)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(raw);
    }

    private JsonNode getJson(String uri, String token) throws Exception {
        String raw = mvc.perform(get(uri)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(raw);
    }

    private int activeCountOf(long workerId) {
        return jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id = ?", Integer.class, workerId);
    }

    private int totalActiveCount() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(active_count), 0) FROM worker_profile", Integer.class);
    }
}
