package com.dhu.fix.modules.sla;

import com.dhu.fix.common.contract.RoleCodes;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 本地单工单 SLA 验收入口集成回归：
 * 验证在 sla_event 为空且全局自动调度关闭时，SYS_ADMIN 仍可独立获取本地验收开关并预览 34/35 工单。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:local_sla_acceptance_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:schema-h2.sql,classpath:schema-m2-h2.sql,classpath:schema-m4-h2.sql,classpath:schema-m1-auth-h2.sql",
        "server.address=127.0.0.1",
        "dhu-fix.dev-actor.enabled=false",
        "dhu-fix.files.enabled=false",
        "dhu-fix.m4.scheduling.enabled=false",
        "dhu-fix.m4.local-acceptance.enabled=true",
        "dhu-fix.dispatch.redis-lock.enabled=false"
})
@ActiveProfiles({"test", "local"})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class LocalSlaAcceptanceIT {

    private static final String PASSWORD = "test-only-valid-password";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private Clock clock;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM order_phase_sla");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM notification");
        jdbc.update("DELETE FROM sla_event");
        jdbc.update("DELETE FROM operation_log");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM worker_area");
        jdbc.update("DELETE FROM worker_skill");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM campus_location");
        jdbc.update("DELETE FROM fault_category");
        jdbc.update("DELETE FROM sys_user_campus");
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("DELETE FROM sys_role");

        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES "
                        + "(1, ?, '报修用户'), (2, ?, '维修人员'), (3, ?, '后勤管理员'), (4, ?, '系统管理员')",
                RoleCodes.REPORTER, RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN, RoleCodes.SYS_ADMIN);

        insertUser(1L, "dhu_admin", 4L);
        insertUser(2L, "reporter01", 1L);
        insertUser(4L, "worker01", 2L);
        insertUser(5L, "worker02", 2L);
        insertUser(6L, "admin_c1", 3L);

        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES "
                + "(1, NULL, 1, '松江校区'), (3, 1, 2, '第一教学楼'), (6, 3, 3, '101教室')");
        jdbc.update("INSERT INTO fault_category (id, name) VALUES (1, '水电故障')");
        jdbc.update("INSERT INTO sys_user_campus (user_id, campus_id, created_by, created_at) VALUES (6, 1, 1, CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, category_id, location_id, capacity, active_count, proficiency) "
                + "VALUES (4, 4, TRUE, 1, 3, 5, 4, 90), (5, 5, TRUE, 1, 3, 5, 4, 85)");
        jdbc.update("INSERT INTO worker_skill (worker_id, category_id, proficiency) VALUES (4, 1, 90), (5, 1, 85)");
        jdbc.update("INSERT INTO worker_area (worker_id, location_id) VALUES (4, 3), (5, 3)");

        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Timestamp phaseStart = Timestamp.from(now.minus(2, ChronoUnit.HOURS));
        Timestamp expiredDeadline = Timestamp.from(now.minus(30, ChronoUnit.MINUTES));

        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, "
                        + "priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, "
                        + "consecutive_timeout_reassigns, created_at, updated_at) "
                        + "VALUES (34, 'M4-TEST-TIMEOUT', 2, 4, 1, 6, 1, '待接单超时测试单', 'URGENT', 'ASSIGNED', 2, 1, 1, ?, ?, 0, ?, ?)",
                phaseStart, expiredDeadline, phaseStart, phaseStart);
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, "
                        + "priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, "
                        + "consecutive_timeout_reassigns, created_at, updated_at) "
                        + "VALUES (35, 'M4-TEST-REPAIR-TIMEOUT', 2, 5, 1, 6, 1, '维修超时测试单', 'HIGH', 'PROCESSING', 3, 1, 1, ?, ?, 0, ?, ?)",
                phaseStart, expiredDeadline, phaseStart, phaseStart);
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, "
                        + "priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, "
                        + "consecutive_timeout_reassigns, created_at, updated_at) "
                        + "VALUES (36, 'M4-GOLD-01', 2, 4, 1, 6, 1, '黄金工单', 'NORMAL', 'ASSIGNED', 2, 1, 1, ?, ?, 0, ?, ?)",
                phaseStart, expiredDeadline, phaseStart, phaseStart);
    }

    @Test
    void emptySlaEventsStillExposesLocalAcceptanceAndAllowsPreviewingOrders34And35() throws Exception {
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM sla_event", Long.class)).isZero();

        String sysAdminToken = login("dhu_admin");
        String logisticsToken = login("admin_c1");

        mvc.perform(get("/api/admin/sla-events")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records").isEmpty())
                .andExpect(jsonPath("$.data.schedulingEnabled").value(false))
                .andExpect(jsonPath("$.data.localAcceptanceEnabled").value(true));

        mvc.perform(get("/api/admin/sla-events")
                        .header("Authorization", "Bearer " + logisticsToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.schedulingEnabled").value(false))
                .andExpect(jsonPath("$.data.localAcceptanceEnabled").value(false));

        mvc.perform(get("/api/admin/sla-local-acceptance/34")
                        .param("orderNo", "M4-TEST-TIMEOUT")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(34))
                .andExpect(jsonPath("$.data.orderNo").value("M4-TEST-TIMEOUT"))
                .andExpect(jsonPath("$.data.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.data.workerId").value(4))
                .andExpect(jsonPath("$.data.repairRound").value(1))
                .andExpect(jsonPath("$.data.version").value(2))
                .andExpect(jsonPath("$.data.eligible").value(true))
                .andExpect(jsonPath("$.data.eventType").value("ACCEPT_TIMEOUT"))
                .andExpect(jsonPath("$.data.event").doesNotExist());

        mvc.perform(get("/api/admin/sla-local-acceptance/35")
                        .param("orderNo", "M4-TEST-REPAIR-TIMEOUT")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(35))
                .andExpect(jsonPath("$.data.orderNo").value("M4-TEST-REPAIR-TIMEOUT"))
                .andExpect(jsonPath("$.data.status").value("PROCESSING"))
                .andExpect(jsonPath("$.data.workerId").value(5))
                .andExpect(jsonPath("$.data.repairRound").value(1))
                .andExpect(jsonPath("$.data.version").value(3))
                .andExpect(jsonPath("$.data.eligible").value(true))
                .andExpect(jsonPath("$.data.eventType").value("REPAIR_TIMEOUT"))
                .andExpect(jsonPath("$.data.event").doesNotExist());

        // 权限与白名单防护
        mvc.perform(get("/api/admin/sla-local-acceptance/34")
                        .param("orderNo", "M4-TEST-TIMEOUT")
                        .header("Authorization", "Bearer " + logisticsToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/sla-local-acceptance/34")
                        .param("orderNo", "M4-TEST-REPAIR-TIMEOUT")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/sla-local-acceptance/36")
                        .param("orderNo", "M4-GOLD-01")
                        .header("Authorization", "Bearer " + sysAdminToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void successfulReassignmentImmediatelySendsReleaseAndReusesNotificationKeysOnCompensation() throws Exception {
        String token = login("dhu_admin");
        String previewResponse = mvc.perform(get("/api/admin/sla-local-acceptance/34")
                        .param("orderNo", "M4-TEST-TIMEOUT")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String deadline = json.readTree(previewResponse).path("data").path("deadline").asText();
        mvc.perform(post("/api/admin/sla-local-acceptance/34/execute")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("orderNo", "M4-TEST-TIMEOUT", "version", 2,
                                "repairRound", 1, "status", "ASSIGNED", "deadline", deadline))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REASSIGNED"));
        assertThat(jdbc.queryForList("SELECT receiver_id FROM notification WHERE order_id = 34 "
                + "AND event_key = 'order:34:v3:REQUEUE_TIMEOUT' ORDER BY receiver_id", Long.class)).containsExactly(4L, 6L);
        assertThat(jdbc.queryForList("SELECT receiver_id FROM notification WHERE order_id = 34 "
                + "AND event_key = 'sla:reassigned:34:1:2:ACCEPT_TIMEOUT'", Long.class)).containsExactly(5L);
        mvc.perform(post("/api/admin/sla-local-acceptance/34/compensate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("orderNo", "M4-TEST-TIMEOUT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.failedFlowIds").isEmpty());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE order_id = 34", Long.class)).isEqualTo(3L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sla_event WHERE order_id = 34", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT version FROM repair_order WHERE id = 34", Long.class)).isEqualTo(4L);
    }

    @Test
    void compensatesTwoHistoricalReleaseRecipientsWithoutReplayingTheOrder() throws Exception {
        Timestamp occurredAt = Timestamp.from(clock.instant());
        jdbc.update("UPDATE repair_order SET version = 6, repair_round = 3, consecutive_timeout_reassigns = 2 WHERE id = 34");
        jdbc.update("INSERT INTO order_flow (order_id, version, repair_round, action, from_status, to_status, "
                        + "campus_id, actor_user_id, old_worker_id, occurred_at) VALUES "
                        + "(34, 3, 2, 'REQUEUE_TIMEOUT', 'ASSIGNED', 'TO_ASSIGN', 1, 1, 4, ?), "
                        + "(34, 5, 3, 'REQUEUE_TIMEOUT', 'ASSIGNED', 'TO_ASSIGN', 1, 1, 5, ?)",
                occurredAt, occurredAt);
        String token = login("dhu_admin");
        for (int run = 0; run < 2; run++) {
            mvc.perform(post("/api/admin/sla-local-acceptance/34/compensate")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("orderNo", "M4-TEST-TIMEOUT"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.checkedFlows").value(2))
                    .andExpect(jsonPath("$.data.failedFlowIds").isEmpty());
        }
        assertThat(jdbc.queryForList("SELECT receiver_id FROM notification WHERE order_id = 34 "
                + "AND event_key = 'order:34:v3:REQUEUE_TIMEOUT' ORDER BY receiver_id", Long.class)).containsExactly(4L, 6L);
        assertThat(jdbc.queryForList("SELECT receiver_id FROM notification WHERE order_id = 34 "
                + "AND event_key = 'order:34:v5:REQUEUE_TIMEOUT' ORDER BY receiver_id", Long.class)).containsExactly(5L, 6L);
        assertThat(jdbc.queryForObject("SELECT version FROM repair_order WHERE id = 34", Long.class)).isEqualTo(6L);
        assertThat(jdbc.queryForObject("SELECT repair_round FROM repair_order WHERE id = 34", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sla_event WHERE order_id = 34", Long.class)).isZero();
    }

    @Test
    void compensateReturnsFailedFlowIdWhenNoValidReceiverExists() throws Exception {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        jdbc.update("UPDATE repair_order SET worker_id = 999 WHERE id = 34");
        jdbc.update("INSERT INTO order_flow (id, order_id, version, repair_round, action, from_status, to_status, "
                        + "campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at) "
                        + "VALUES (99, 34, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', 1, 1, NULL, 999, '缺失维修员', ?)",
                Timestamp.from(now.minus(5, ChronoUnit.MINUTES)));

        String sysAdminToken = login("dhu_admin");
        mvc.perform(post("/api/admin/sla-local-acceptance/34/compensate")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("orderNo", "M4-TEST-TIMEOUT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkedFlows").value(1))
                .andExpect(jsonPath("$.data.failedFlowIds[0]").value(99));
    }

    @Test
    void compensateSkipsObsoleteHistoricalAssignmentsWithoutErrorAndKeepsCurrentAssignment() throws Exception {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Timestamp t = Timestamp.from(now.minus(5, ChronoUnit.MINUTES));
        jdbc.update("UPDATE repair_order SET version = 4, repair_round = 2, worker_id = 5, consecutive_timeout_reassigns = 1 WHERE id = 34");
        jdbc.update("INSERT INTO order_flow (id, order_id, version, repair_round, action, from_status, to_status, "
                        + "campus_id, actor_user_id, old_worker_id, new_worker_id, reason, occurred_at) VALUES "
                        + "(91, 34, 2, 1, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', 1, 1, NULL, 4, '人工派单', ?), "
                        + "(92, 34, 3, 2, 'REQUEUE_TIMEOUT', 'ASSIGNED', 'TO_ASSIGN', 1, NULL, 4, NULL, '接单超时自动重派', ?), "
                        + "(93, 34, 4, 2, 'ASSIGN', 'TO_ASSIGN', 'ASSIGNED', 1, NULL, NULL, 5, '超时重派', ?)",
                t, t, t);

        String sysAdminToken = login("dhu_admin");
        mvc.perform(post("/api/admin/sla-local-acceptance/34/compensate")
                        .header("Authorization", "Bearer " + sysAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("orderNo", "M4-TEST-TIMEOUT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkedFlows").value(3))
                .andExpect(jsonPath("$.data.failedFlowIds").isEmpty());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE order_id = 34 AND event_key = 'order:34:v2:ASSIGN'", Long.class))
                .isZero();
        assertThat(jdbc.queryForList("SELECT receiver_id FROM notification WHERE order_id = 34 AND event_key = 'order:34:v3:REQUEUE_TIMEOUT' ORDER BY receiver_id", Long.class))
                .containsExactly(4L, 6L);
        assertThat(jdbc.queryForList("SELECT receiver_id FROM notification WHERE order_id = 34 AND event_key = 'sla:reassigned:34:1:2:ACCEPT_TIMEOUT'", Long.class))
                .containsExactly(5L);
        assertThat(jdbc.queryForObject("SELECT content FROM notification WHERE order_id = 34 AND event_key = 'sla:reassigned:34:1:2:ACCEPT_TIMEOUT'", String.class))
                .isEqualTo("工单#34因接单超时已自动改派给您，请及时接单。");
    }

    private void insertUser(long id, String username, long roleId) {
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, auth_version, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, 'ENABLED', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                id, username, passwordEncoder.encode(PASSWORD), username);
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
}
