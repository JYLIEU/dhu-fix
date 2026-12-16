package com.dhu.fix.modules.sla;

import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.sla.controller.SlaAdminController;
import com.dhu.fix.modules.stub.InMemoryWorkOrderStub;
import com.dhu.fix.modules.stub.TestIdentityStub;
import com.dhu.fix.security.JwtTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M4-05 真实 Spring Task 定时调度集成测试（开启 @EnableScheduling 与真实 UTC Clock，无 Stub）：
 * 验证生产 SlaScanTask 定时调度真实触发，且多次自动触发严格幂等（0 重复事件、0 重复通知）。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:m4_real_sched_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:schema-h2.sql,classpath:schema-m2-h2.sql,classpath:schema-m4-h2.sql,classpath:schema-m1-auth-h2.sql",
        "dhu-fix.dev-actor.enabled=false",
        "dhu-fix.files.enabled=false",
        "dhu-fix.m4.scheduling.enabled=true",
        "dhu-fix.m4.sla.scan-cron=* * * * * ?",
        "dhu-fix.dispatch.redis-lock.enabled=false"
})
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SlaRealSchedulingIT {

    @Autowired
    private ConfigurableApplicationContext context;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ScheduledTaskHolder scheduledTaskHolder;
    @Autowired
    private SlaAdminController slaAdminController;
    @Autowired
    private JwtTokenService tokens;

    @BeforeEach
    void setUp() {
        assertThat(context.getBeansOfType(InMemoryWorkOrderStub.class)).isEmpty();
        assertThat(context.getBeansOfType(TestIdentityStub.class)).isEmpty();

        jdbc.update("DELETE FROM order_phase_sla");
        jdbc.update("DELETE FROM dispatch_command");
        jdbc.update("DELETE FROM dispatch_record");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM notification");
        jdbc.update("DELETE FROM sla_event");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM dispatch_config");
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
                + "(1, ?, '报修用户'), (2, ?, '维修人员'), (3, ?, '后勤管理员')",
                RoleCodes.REPORTER, RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN);
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, auth_version, created_at, updated_at) VALUES "
                + "(101, 'rep', 'h', 'rep', 'ENABLED', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP), "
                + "(201, 'w1', 'h', 'w1', 'ENABLED', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP), "
                + "(202, 'w2', 'h', 'w2', 'ENABLED', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (101, 1), (201, 2), (202, 2)");
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES "
                + "(3, NULL, 1, '松江校区'), (2, 3, 2, '教学楼'), (1, 2, 3, '101室')");
        jdbc.update("INSERT INTO fault_category (id, name) VALUES (1, '水电')");
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, category_id, location_id, capacity, active_count, proficiency) VALUES "
                + "(1001, 201, TRUE, 1, 1, 5, 1, 90), (1002, 202, TRUE, 1, 1, 5, 0, 85)");
        jdbc.update("INSERT INTO worker_skill (worker_id, category_id, proficiency) VALUES (1001, 1, 90), (1002, 1, 85)");
        jdbc.update("INSERT INTO worker_area (worker_id, location_id) VALUES (1001, 1), (1002, 1)");
        jdbc.update("INSERT INTO dispatch_config (strategy) VALUES ('ROUND_ROBIN')");
    }

    @Test
    void realSpringSchedulerShouldScanIdempotentlyWithoutManualInvocation() throws Exception {
        assertThat(scheduledTaskHolder.getScheduledTasks()).isNotEmpty();

        Instant now = Instant.now();
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, "
                        + "priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, created_at, updated_at) "
                        + "VALUES (901, 'WX-SCHED-1', 101, 1001, 1, 1, 3, '调度超时', 'NORMAL', 'ASSIGNED', 2, 1, 1, ?, ?, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                Timestamp.from(now.minusSeconds(300)), Timestamp.from(now.minusSeconds(60)));
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, campus_id, title, "
                        + "priority, status, version, repair_round, sla_rule_version, phase_started_at, deadline, consecutive_timeout_reassigns, created_at, updated_at) "
                        + "VALUES (902, 'WX-SCHED-2', 101, 1001, 1, 1, 3, '待验收超时', 'NORMAL', 'TO_ACCEPT', 4, 1, 1, ?, NULL, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                Timestamp.from(now.minus(Duration.ofHours(25))));

        // 等待真实 Spring 调度线程自动完成至少一次完整扫描
        long deadlineMs = System.currentTimeMillis() + 8000L;
        boolean ready = false;
        while (System.currentTimeMillis() < deadlineMs) {
            Long reassigned = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM sla_event WHERE order_id = 901 AND status = 'REASSIGNED'", Long.class);
            Long reminded = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM sla_event WHERE order_id = 902 AND status = 'NOTIFIED'", Long.class);
            if (Long.valueOf(1L).equals(reassigned) && Long.valueOf(1L).equals(reminded)) {
                ready = true;
                break;
            }
            TimeUnit.MILLISECONDS.sleep(200);
        }
        assertThat(ready).as("Real Spring @Scheduled SlaScanTask should process due orders automatically").isTrue();

        // 继续等待 2.5 秒让真实定时器再触发至少 2 次扫描，验证严格幂等
        TimeUnit.MILLISECONDS.sleep(2500);

        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM sla_event WHERE order_id = 901", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM sla_event WHERE order_id = 902", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM notification WHERE order_id = 901", Long.class)).isEqualTo(2L);
        assertThat(jdbc.queryForList("SELECT receiver_id FROM notification WHERE order_id = 901 "
                + "AND event_key = 'order:901:v3:REQUEUE_TIMEOUT'", Long.class)).containsExactly(201L);
        assertThat(jdbc.queryForList("SELECT receiver_id FROM notification WHERE order_id = 901 "
                + "AND event_key = 'sla:reassigned:901:1:2:ACCEPT_TIMEOUT'", Long.class)).containsExactly(202L);
        assertThat(jdbc.queryForObject("SELECT COUNT(1) FROM notification WHERE order_id = 902", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT worker_id FROM repair_order WHERE id = 901", Long.class)).isEqualTo(1002L);

        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES (4, ?, 'System administrator')", RoleCodes.SYS_ADMIN);
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (101, 4)");
        var claims = tokens.parse(tokens.issue(101L, 1L));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(claims, null, List.of()));
        try {
            assertThat(slaAdminController.listEvents(null).data().schedulingEnabled()).isTrue();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
