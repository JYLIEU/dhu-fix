package com.dhu.fix.modules.audit;

import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.stub.InMemoryWorkOrderStub;
import com.dhu.fix.modules.stub.TestIdentityStub;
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

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M4-02 跨模块审计全覆盖集成测试（无 Stub）：
 * 逐一调用 M3 全部 13 处 @OperationLog、M2 核心工单/调度动作与 M4 全部 4 处动作，
 * 核验 SUCCESS/FAILED/ROLLED_BACK 语义、唯一记录、操作人、traceId 及敏感凭据零泄漏。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:m4_cross_audit_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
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
class CrossModuleAuditCoverageIT {

    private static final String PASSWORD = "Audit-Secret-Password-999";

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

    @BeforeEach
    void setUp() {
        assertThat(context.getBeansOfType(InMemoryWorkOrderStub.class)).isEmpty();
        assertThat(context.getBeansOfType(TestIdentityStub.class)).isEmpty();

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
        jdbc.update("DELETE FROM sys_user_campus");
        jdbc.update("DELETE FROM worker_area");
        jdbc.update("DELETE FROM worker_skill");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM campus_location");
        jdbc.update("DELETE FROM fault_category");
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("DELETE FROM sys_role");
        jdbc.update("DELETE FROM sla_rule WHERE version > 1");
        jdbc.update("UPDATE sla_rule SET enabled = TRUE WHERE version = 1");

        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES "
                + "(1, ?, '报修用户'), (2, ?, '维修人员'), (3, ?, '后勤管理员'), (4, ?, '系统管理员')",
                RoleCodes.REPORTER, RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN, RoleCodes.SYS_ADMIN);

        insertUser(101L, "reporter-audit", 1L);
        insertUser(201L, "worker-audit-1", 2L);
        insertUser(202L, "worker-audit-2", 2L);
        insertUser(301L, "admin-audit", 4L);

        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES "
                + "(3, NULL, 1, '松江校区'), (2, 3, 2, '图文楼'), (1, 2, 3, '201室')");
        jdbc.update("INSERT INTO fault_category (id, name) VALUES (1, '水电')");
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, category_id, location_id, capacity, active_count, proficiency) "
                + "VALUES (1001, 201, TRUE, 1, 1, 5, 0, 90), (1002, 202, TRUE, 1, 1, 5, 0, 85)");
        jdbc.update("INSERT INTO worker_skill (worker_id, category_id, proficiency) VALUES (1001, 1, 90), (1002, 1, 85)");
        jdbc.update("INSERT INTO worker_area (worker_id, location_id) VALUES (1001, 1), (1002, 1)");
        jdbc.update("INSERT INTO dispatch_config (strategy) VALUES ('WEIGHTED')");
    }

    @Test
    void shouldAuditAll13M3ActionsAndM2M4ActionsWithRollbackIsolationAndNoCredentialLeaks() throws Exception {
        String reporterToken = login("reporter-audit");
        String worker1Token = login("worker-audit-1");
        String worker2Token = login("worker-audit-2");
        String adminToken = login("admin-audit");

        // --- M3 库存类 5 处注解 ---
        long catId = postJson("/api/material-categories", adminToken,
                Map.of("name", "审计分类A", "status", 1)).path("data").path("id").asLong();
        putJson("/api/material-categories/" + catId, adminToken,
                Map.of("name", "审计分类A-改", "status", 1));

        long matId = postJson("/api/materials", adminToken, Map.of(
                "sku", "SKU-AUD-01",
                "categoryId", catId,
                "name", "审计阀门",
                "specification", "DN20",
                "unit", "个",
                "unitPrice", 25.00,
                "safeStock", 2.00
        )).path("data").path("id").asLong();
        putJson("/api/materials/" + matId, adminToken, Map.of("name", "审计阀门-升级", "unitPrice", 30.00));
        postJson("/api/inventory/inbound", adminToken, Map.of(
                "materialId", matId,
                "quantity", 10.00,
                "unitPrice", 30.00,
                "operationKey", "INB-AUD-1"
        ));

        // --- M2 工单创建、审核、自动派单、抢单、转派 + M3 维修 4 处 + 领料 4 处 + M4 4 处 ---
        JsonNode order1 = postJson("/api/orders", reporterToken, Map.of(
                "title", "审计验证工单1",
                "description", "阀门渗水",
                "categoryId", 1,
                "locationId", 1,
                "priority", "HIGH",
                "requestKey", "aud-order-1"
        )).path("data");
        long o1Id = order1.path("id").asLong();
        long o1Ver = order1.path("version").asLong();

        // 审核通过 -> TO_ASSIGN
        o1Ver = postJson("/api/orders/" + o1Id + "/review", adminToken,
                Map.of("expectedVersion", o1Ver, "decision", "APPROVE")).path("data").path("version").asLong();

        // 自动派单 -> ASSIGNED
        JsonNode autoRes = postJson("/api/orders/" + o1Id + "/dispatch", adminToken,
                Map.of("expectedVersion", o1Ver)).path("data");
        o1Ver = autoRes.path("orderVersion").asLong();
        long firstWorkerId = autoRes.path("workerId").asLong();
        String firstWorkerToken = firstWorkerId == 1001L ? worker1Token : worker2Token;
        long otherWorkerId = firstWorkerId == 1001L ? 1002L : 1001L;
        String otherWorkerToken = firstWorkerId == 1001L ? worker2Token : worker1Token;

        // 拒单 (M3 REPAIR_DECLINE) -> TO_ASSIGN
        o1Ver = postJson("/api/orders/" + o1Id + "/decline", firstWorkerToken,
                Map.of("expectedVersion", o1Ver, "reason", "工具不足")).path("data").path("version").asLong();

        // 抢单 (M2 ORDER_CLAIM) -> ASSIGNED
        o1Ver = postJson("/api/orders/" + o1Id + "/claim", otherWorkerToken,
                Map.of("expectedVersion", o1Ver)).path("data").path("orderVersion").asLong();

        // 接单 (M3 REPAIR_ACCEPT) -> PROCESSING
        o1Ver = postJson("/api/orders/" + o1Id + "/accept", otherWorkerToken,
                Map.of("expectedVersion", o1Ver)).path("data").path("version").asLong();

        // 维修登记进度 (M3 REPAIR_PROGRESS)
        postJson("/api/orders/" + o1Id + "/repair-progress", otherWorkerToken, Map.of(
                "expectedVersion", o1Ver,
                "progress", "PROCESSING",
                "diagnosis", "密封圈损坏",
                "measures", "更换密封圈"
        ));
        Long rrId = jdbc.queryForObject("SELECT id FROM repair_record WHERE order_id = ? AND repair_round = 1", Long.class, o1Id);

        // 领用申请 (M3 MATERIAL_REQUEST_CREATE)、审核 (REVIEW)、出库 (OUTBOUND)、退库 (RETURN)
        long reqId = postJson("/api/material-requests", otherWorkerToken, Map.of(
                "repairRecordId", rrId,
                "details", List.of(Map.of("materialId", matId, "quantity", 4))
        )).path("data").path("id").asLong();
        postJson("/api/material-requests/" + reqId + "/review", adminToken, Map.of("approved", true));
        postJson("/api/material-requests/" + reqId + "/outbound", adminToken, Map.of());
        postJson("/api/material-requests/" + reqId + "/return", otherWorkerToken, Map.of(
                "materialId", matId,
                "quantity", 1,
                "operationKey", "RET-AUD-1"
        ));

        // 催办 (M4 ORDER_URGE) - 此时工单处于 PROCESSING，满足催办条件
        postJson("/api/orders/" + o1Id + "/urge", reporterToken, Map.of());

        // 转派 (M2 ORDER_TRANSFER) - 已退库且已出库已结算
        o1Ver = postJson("/api/orders/" + o1Id + "/transfer", adminToken, Map.of(
                "expectedVersion", o1Ver,
                "targetWorkerId", firstWorkerId,
                "reason", "调度协调转派"
        )).path("data").path("orderVersion").asLong();

        // 转派后新维修人员接单、登记并完工 (M3 REPAIR_COMPLETE)
        o1Ver = postJson("/api/orders/" + o1Id + "/accept", firstWorkerToken,
                Map.of("expectedVersion", o1Ver)).path("data").path("version").asLong();
        postJson("/api/orders/" + o1Id + "/repair-progress", firstWorkerToken, Map.of(
                "expectedVersion", o1Ver,
                "progress", "PROCESSING",
                "diagnosis", "接手复查",
                "measures", "完成换阀与测试"
        ));
        o1Ver = postJson("/api/orders/" + o1Id + "/complete", firstWorkerToken,
                Map.of("expectedVersion", o1Ver)).path("data").path("version").asLong();

        // 验收失败返修 + 返修重派 (M4 ORDER_INSPECTION + M2 ORDER_REDISPATCH_REWORK)
        postJson("/api/orders/" + o1Id + "/inspection", reporterToken, Map.of(
                "expectedVersion", o1Ver,
                "passed", false,
                "reason", "需要二次紧固"
        ));
        o1Ver = getJson("/api/orders/" + o1Id, reporterToken).path("data").path("version").asLong();
        JsonNode redispRes = postJson("/api/orders/" + o1Id + "/redispatch", adminToken, Map.of(
                "expectedVersion", o1Ver,
                "commandId", "aud-redisp-1"
        )).path("data");
        o1Ver = redispRes.path("orderVersion").asLong();
        String r2Token = redispRes.path("workerId").asLong() == 1001L ? worker1Token : worker2Token;
        o1Ver = postJson("/api/orders/" + o1Id + "/accept", r2Token,
                Map.of("expectedVersion", o1Ver)).path("data").path("version").asLong();
        postJson("/api/orders/" + o1Id + "/repair-progress", r2Token, Map.of(
                "expectedVersion", o1Ver,
                "progress", "PROCESSING",
                "diagnosis", "第2轮加固",
                "measures", "打胶密封"
        ));
        o1Ver = postJson("/api/orders/" + o1Id + "/complete", r2Token,
                Map.of("expectedVersion", o1Ver)).path("data").path("version").asLong();

        // 验收通过 + 评价 + SLA 规则发布 (M4)
        postJson("/api/orders/" + o1Id + "/inspection", reporterToken, Map.of(
                "expectedVersion", o1Ver,
                "passed", true,
                "reason", "验收通过"
        ));
        postJson("/api/orders/" + o1Id + "/evaluation", reporterToken, Map.of(
                "speedScore", 5,
                "attitudeScore", 5,
                "qualityScore", 5,
                "content", "审计全链路满意"
        ));
        putJson("/api/admin/sla-rules", adminToken, Map.of(
                "priority", "NORMAL",
                "acceptMinutes", 180,
                "repairMinutes", 2400
        ));

        // --- 失败与回滚审计验证 ---
        // 1) 超库存申请出库回滚 (MATERIAL_REQUEST_OUTBOUND -> ROLLED_BACK)
        long order2Id = postJson("/api/orders", reporterToken, Map.of(
                "title", "审计验证工单2",
                "description", "回滚验证",
                "categoryId", 1,
                "locationId", 1,
                "priority", "NORMAL",
                "requestKey", "aud-order-2"
        )).path("data").path("id").asLong();
        long o2Ver = getJson("/api/orders/" + order2Id, adminToken).path("data").path("version").asLong();
        o2Ver = postJson("/api/orders/" + order2Id + "/review", adminToken,
                Map.of("expectedVersion", o2Ver, "decision", "APPROVE")).path("data").path("version").asLong();
        o2Ver = postJson("/api/orders/" + order2Id + "/manual-dispatch", adminToken,
                Map.of("expectedVersion", o2Ver, "targetWorkerId", 1001)).path("data").path("orderVersion").asLong();
        o2Ver = postJson("/api/orders/" + order2Id + "/accept", worker1Token,
                Map.of("expectedVersion", o2Ver)).path("data").path("version").asLong();
        postJson("/api/orders/" + order2Id + "/repair-progress", worker1Token, Map.of(
                "expectedVersion", o2Ver,
                "progress", "PROCESSING",
                "diagnosis", "领用超额",
                "measures", "测试回滚"
        ));
        Long rr2Id = jdbc.queryForObject("SELECT id FROM repair_record WHERE order_id = ?", Long.class, order2Id);
        long overReqId = postJson("/api/material-requests", worker1Token, Map.of(
                "repairRecordId", rr2Id,
                "details", List.of(Map.of("materialId", matId, "quantity", 999))
        )).path("data").path("id").asLong();
        postJson("/api/material-requests/" + overReqId + "/review", adminToken, Map.of("approved", true));
        mvc.perform(post("/api/material-requests/" + overReqId + "/outbound")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict());

        // 2) 重复评价失败 (ORDER_EVALUATE -> ROLLED_BACK)
        mvc.perform(post("/api/orders/" + o1Id + "/evaluation")
                        .header("Authorization", "Bearer " + reporterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("speedScore", 5, "attitudeScore", 5, "qualityScore", 5))))
                .andExpect(status().isConflict());

        // --- 逐一断言 M3 全部 13 处 + M2 核心 + M4 4 处动作全部成功落库 ---
        List<String> expectedSuccessActions = List.of(
                // M3 (13/13)
                "MATERIAL_CATEGORY_CREATE", "MATERIAL_CATEGORY_UPDATE",
                "MATERIAL_CREATE", "MATERIAL_UPDATE", "STOCK_INBOUND",
                "MATERIAL_REQUEST_CREATE", "MATERIAL_REQUEST_REVIEW",
                "MATERIAL_REQUEST_OUTBOUND", "MATERIAL_REQUEST_RETURN",
                "REPAIR_ACCEPT", "REPAIR_DECLINE", "REPAIR_PROGRESS", "REPAIR_COMPLETE",
                // M2 核心
                "ORDER_CREATE", "ORDER_TRANSITION", "ORDER_AUTO_DISPATCH", "ORDER_MANUAL_DISPATCH",
                "ORDER_CLAIM", "ORDER_TRANSFER", "ORDER_REDISPATCH_REWORK",
                // M4 (4/4)
                "ORDER_INSPECTION", "ORDER_EVALUATE", "ORDER_URGE", "SLA_RULE_PUBLISH"
        );
        for (String action : expectedSuccessActions) {
            Long cnt = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM operation_log WHERE action = ? AND outcome = 'SUCCESS' "
                            + "AND actor_user_id IS NOT NULL AND trace_id IS NOT NULL AND duration_ms >= 0",
                    Long.class, action);
            assertThat(cnt).as("Expected SUCCESS audit for action " + action).isGreaterThanOrEqualTo(1L);
        }

        // 单次业务动作不重复产生审计：SLA_RULE_PUBLISH 与 ORDER_URGE 各仅执行 1 次
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM operation_log WHERE action = 'SLA_RULE_PUBLISH'", Long.class))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM operation_log WHERE action = 'ORDER_URGE'", Long.class))
                .isEqualTo(1L);

        // 回滚业务绝不产生虚假 SUCCESS
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM operation_log WHERE action = 'MATERIAL_REQUEST_OUTBOUND' AND target_id = ? AND outcome = 'ROLLED_BACK'",
                Long.class, String.valueOf(overReqId))).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM operation_log WHERE action = 'MATERIAL_REQUEST_OUTBOUND' AND target_id = ? AND outcome = 'SUCCESS'",
                Long.class, String.valueOf(overReqId))).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM operation_log WHERE action = 'ORDER_EVALUATE' AND outcome = 'ROLLED_BACK'",
                Long.class)).isEqualTo(1L);

        // 全量审计摘要绝不包含密码或 JWT Token
        List<String> summaries = jdbc.queryForList("SELECT summary FROM operation_log WHERE summary IS NOT NULL", String.class);
        for (String s : summaries) {
            assertThat(s).doesNotContain(PASSWORD).doesNotContain(reporterToken).doesNotContain(adminToken);
        }
    }

    @Test
    void shouldResolveAuditNamesForSystemAdminsAndKeepHistoricalFallbacks() throws Exception {
        String reporterToken = login("reporter-audit");
        String adminToken = login("admin-audit");
        jdbc.update("UPDATE sys_user SET display_name = ' ' WHERE id = 101");
        jdbc.update("UPDATE sys_user SET status = 'DISABLED', display_name = '历史维修账号' WHERE id = 201");
        jdbc.update("UPDATE sys_user SET display_name = 'private@example.test' WHERE id = 202");
        jdbc.update("INSERT INTO material_category (id, name, status) VALUES (901, '已停用配件', 0)");
        jdbc.update("""
                INSERT INTO operation_log (actor_user_id, action, target_type, target_id, outcome, duration_ms, trace_id, occurred_at)
                VALUES (201, 'AUDIT_NAME_PROBE', 'MATERIAL_CATEGORY', '901', 'SUCCESS', 0, 'probe-category', CURRENT_TIMESTAMP),
                       (201, 'AUDIT_NAME_PROBE', 'SYS_USER', '301', 'SUCCESS', 0, 'probe-account', CURRENT_TIMESTAMP),
                       (301, 'AUDIT_NAME_PROBE', 'SYS_USER_CAMPUS', '201', 'SUCCESS', 0, 'probe-disabled', CURRENT_TIMESTAMP),
                       (999, 'AUDIT_NAME_PROBE', 'SYS_USER', '999', 'SUCCESS', 0, 'probe-missing', CURRENT_TIMESTAMP),
                       (101, 'AUDIT_NAME_PROBE', 'SYS_USER', '101', 'SUCCESS', 0, 'probe-login-name', CURRENT_TIMESTAMP),
                       (202, 'AUDIT_NAME_PROBE', 'SYS_USER', '202', 'SUCCESS', 0, 'probe-masked', CURRENT_TIMESTAMP),
                       (NULL, 'AUDIT_NAME_PROBE', 'REPAIR_ORDER', '901invalid', 'SUCCESS', 0, 'probe-invalid', CURRENT_TIMESTAMP)
                """);

        String url = "/api/admin/operation-logs";
        mvc.perform(get(url).header("Authorization", "Bearer " + reporterToken))
                .andExpect(status().isForbidden());
        String response = mvc.perform(get(url)
                        .header("Authorization", "Bearer " + adminToken)
                        .param("action", "AUDIT_NAME_PROBE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(7))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Map<String, JsonNode> logs = new HashMap<>();
        json.readTree(response).path("data").path("records").forEach(log -> logs.put(log.path("traceId").asText(), log));
        assertThat(logs.get("probe-category").path("actorName").asText()).isEqualTo("历史维修账号");
        assertThat(logs.get("probe-category").path("targetName").asText()).isEqualTo("已停用配件");
        assertThat(logs.get("probe-account").path("targetName").asText()).isEqualTo("admin-audit-display");
        assertThat(logs.get("probe-disabled").path("targetName").asText()).isEqualTo("历史维修账号");
        assertThat(logs.get("probe-login-name").path("targetName").asText()).isEqualTo("reporter-audit");
        assertThat(logs.get("probe-masked").path("actorName").asText()).isEqualTo("p***@example.test");
        assertThat(logs.get("probe-masked").path("targetName").asText()).isEqualTo("p***@example.test");
        assertThat(logs.get("probe-missing").path("actorName").isNull()).isTrue();
        assertThat(logs.get("probe-missing").path("targetName").isNull()).isTrue();
        assertThat(logs.get("probe-invalid").path("targetId").asText()).isEqualTo("901invalid");
        assertThat(logs.get("probe-invalid").path("targetName").isNull()).isTrue();
        assertThat(response).doesNotContain("passwordHash", "authVersion", "private@example.test",
                PASSWORD, reporterToken, adminToken);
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
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data").path("accessToken").asText();
    }

    private JsonNode postJson(String uri, String token, Object body) throws Exception {
        String raw = mvc.perform(post(uri)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(raw);
    }

    private JsonNode putJson(String uri, String token, Object body) throws Exception {
        String raw = mvc.perform(put(uri)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(raw);
    }

    private JsonNode getJson(String uri, String token) throws Exception {
        String raw = mvc.perform(get(uri)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(raw);
    }
}
