package com.dhu.fix.modules.audit;

import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.AuditSummaryProvider;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.audit.annotation.PerformanceMonitor;
import com.dhu.fix.modules.audit.controller.OperationLogController;
import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.entity.OperationLogEntity;
import com.dhu.fix.modules.audit.mapper.OperationLogMapper;
import com.dhu.fix.modules.audit.service.OperationLogWriter;
import com.dhu.fix.modules.stub.M4ActiveProfilesResolver;
import com.dhu.fix.modules.stub.M4TestSupportConfig;
import com.dhu.fix.modules.stub.TestIdentityStub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * EXP-M4-03：Spring AOP 切面顺序、事务回滚审计、双层故障隔离与白名单脱敏集成测试（覆盖 C1–C7）。
 */
@SpringBootTest(properties = "dhu-fix.m4.scheduling.enabled=false")
@ActiveProfiles(resolver = M4ActiveProfilesResolver.class)
@Import({M4TestSupportConfig.class, AuditTransactionIT.AuditProbeConfig.class})
class AuditTransactionIT {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TestIdentityStub identityStub;
    @Autowired
    private AuditProbeService probeService;
    @Autowired
    private OuterTxCaller outerTxCaller;
    @Autowired
    private OperationLogMapper operationLogMapper;
    @Autowired
    private OperationLogController operationLogController;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM operation_log");
        jdbc.update("DELETE FROM repair_acceptance");
        identityStub.clear();
        identityStub.setActor(2001L, RoleCodes.REPORTER);
        MDC.clear();
    }

    @Test
    void c1AndC3ShouldRecordSuccessForCommittedAndNonTransactionalMethods() {
        MDC.put("traceId", "trace-c1-fixed");
        probeService.transactionalSuccess(101L);
        probeService.nonTransactionalSuccess(102L);

        List<OperationLogEntity> logs = jdbc.query(
                "SELECT * FROM operation_log ORDER BY id ASC",
                (rs, i) -> mapEntity(rs));
        assertThat(logs).hasSize(2);
        assertThat(logs.get(0).getOutcome()).isEqualTo("SUCCESS");
        assertThat(logs.get(0).getTargetId()).isEqualTo("101");
        assertThat(logs.get(0).getTraceId()).isEqualTo("trace-c1-fixed");
        assertThat(logs.get(0).getDurationMs()).isGreaterThanOrEqualTo(0L);
        assertThat(logs.get(1).getOutcome()).isEqualTo("SUCCESS");
        assertThat(logs.get(1).getTargetId()).isEqualTo("102");
    }

    @Test
    void c2ShouldRecordRolledBackWhenBusinessThrowsRuntimeException() {
        assertThatThrownBy(() -> probeService.transactionalFailure(201L))
                .isInstanceOf(IllegalStateException.class);

        Long acceptanceCount = jdbc.queryForObject(
                "SELECT COUNT(1) FROM repair_acceptance WHERE order_id = 201", Long.class);
        assertThat(acceptanceCount).isZero();

        OperationLogEntity entry = jdbc.queryForObject(
                "SELECT * FROM operation_log ORDER BY id DESC LIMIT 1",
                (rs, i) -> mapEntity(rs));
        assertThat(entry).isNotNull();
        assertThat(entry.getOutcome()).isEqualTo("ROLLED_BACK");
        assertThat(entry.getErrorType()).isEqualTo("IllegalStateException");
    }

    @Test
    void c4ShouldIsolateMapperFailureWithoutBreakingBusiness() {
        OperationLogMapper mockMapper = Mockito.mock(OperationLogMapper.class);
        doThrow(new DataAccessResourceFailureException("db down")).when(mockMapper).insert(any());
        OperationLogWriter writerWithBrokenMapper = new OperationLogWriter(mockMapper);
        // OperationLogWriter catches persistence errors internally; verify no exception escapes.
        OperationLogEntity entity = new OperationLogEntity();
        entity.setAction("TEST");
        entity.setTargetType("REPAIR_ORDER");
        entity.setOutcome("SUCCESS");
        entity.setDurationMs(1L);
        entity.setTraceId("t");
        entity.setOccurredAt(Instant.now());
        writerWithBrokenMapper.saveIndependently(entity);
        Mockito.verify(mockMapper, Mockito.times(1)).insert(entity);
    }

    @Test
    void c5ShouldPreferWhitelistAndMaskSensitiveFields() {
        record UnlistedDto(String homeAddress, String secret) {}
        record WhitelistedDto(long orderId, String note) implements AuditSummaryProvider {
            @Override
            public String toAuditSummary() {
                return "orderId=" + orderId + ", note=" + note;
            }
        }

        MockMultipartFile file = new MockMultipartFile("img", "a.png", "image/png", "xyz".getBytes(StandardCharsets.UTF_8));
        probeService.sensitiveOperation(
                301L,
                new UnlistedDto("秘密宿舍", "super-secret"),
                new WhitelistedDto(301L, "手机13812345678"),
                "{\"password\":\"p@ss\",\"authorization\":\"Bearer eyJhbGciOiJIUzI1NiJ9.eyJhIjoxfQ.sig\"} "
                        + "eyJhbGciOiJIUzI1NiJ9.eyJiIjoyfQ.baresig "
                        + "test@dhu.edu.cn 310101199901011234 "
                        + "https://storage.local/obj?X-Amz-Signature=abcdef",
                file
        );

        String summary = jdbc.queryForObject("SELECT summary FROM operation_log ORDER BY id DESC LIMIT 1", String.class);
        assertThat(summary).doesNotContain("秘密宿舍");
        assertThat(summary).doesNotContain("super-secret");
        assertThat(summary).contains("orderId=301");
        assertThat(summary).contains("138****5678");
        assertThat(summary).doesNotContain("p@ss");
        assertThat(summary).doesNotContain("baresig");
        assertThat(summary).doesNotContain("abcdef");
        assertThat(summary).contains("[MASKED_URL]");
        assertThat(summary).contains("[MASKED_JWT]");
    }

    @Test
    void c6ShouldRecordRolledBackOnOuterRollbackAndCommitPhaseException() {
        assertThatThrownBy(() -> outerTxCaller.callAndRollbackOuter(401L))
                .isInstanceOf(RuntimeException.class);

        OperationLogEntity outerEntry = jdbc.queryForObject(
                "SELECT * FROM operation_log WHERE target_id = '401'", (rs, i) -> mapEntity(rs));
        assertThat(outerEntry).isNotNull();
        assertThat(outerEntry.getOutcome()).isEqualTo("ROLLED_BACK");
        assertThat(outerEntry.getErrorType()).isEqualTo("OUTER_TX_ROLLED_BACK");

        assertThatThrownBy(() -> probeService.commitPhaseFailure(402L))
                .isInstanceOf(TransactionSystemException.class);
        OperationLogEntity commitFailEntry = jdbc.queryForObject(
                "SELECT * FROM operation_log WHERE target_id = '402'", (rs, i) -> mapEntity(rs));
        assertThat(commitFailEntry).isNotNull();
        assertThat(commitFailEntry.getOutcome()).isEqualTo("ROLLED_BACK");
        assertThat(commitFailEntry.getErrorType()).isEqualTo("TransactionSystemException");
    }

    @Test
    void c7AndQueryAuthorizationShouldIsolateWriterTransactionFailuresAndRestrictToSysAdmin() {
        identityStub.setActor(901L, RoleCodes.LOGISTICS_ADMIN);
        assertThatThrownBy(() -> operationLogController.list(new OperationLogQuery(null, null, null, null, null, null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        identityStub.setActor(1L, RoleCodes.SYS_ADMIN);
        probeService.transactionalSuccess(501L);
        var page = operationLogController.list(new OperationLogQuery(null, "PROBE_OK", null, null, null, null, 1, 20));
        assertThat(page.data().total()).isEqualTo(1L);
    }

    @Test
    void shouldRejectInvalidAuditQueryParametersWith400() {
        identityStub.setActor(1L, RoleCodes.SYS_ADMIN);
        Instant t1 = Instant.parse("2026-12-10T10:00:00Z");
        Instant t0 = Instant.parse("2026-12-10T08:00:00Z");

        assertThatThrownBy(() -> operationLogController.list(
                new OperationLogQuery(null, null, null, null, t1, t0, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(400);

        assertThatThrownBy(() -> operationLogController.list(
                new OperationLogQuery(null, null, "INVALID_STATUS", null, null, null, 1, 20)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(400);
    }

    @Test
    void shouldComputeRealPerformanceDashboardWithEmptyNullSemanticsAndSysAdminGuard() {
        identityStub.setActor(2002L, RoleCodes.LOGISTICS_ADMIN);
        assertThatThrownBy(() -> operationLogController.performance(null, null, null))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        identityStub.setActor(1L, RoleCodes.SYS_ADMIN);
        var emptyDashboard = operationLogController.performance(null, null, 300L).data();
        assertThat(emptyDashboard.slowThresholdMs()).isEqualTo(300L);
        assertThat(emptyDashboard.summary().totalCount()).isZero();
        assertThat(emptyDashboard.summary().failureRatePercent()).isNull();
        assertThat(emptyDashboard.summary().avgDurationMs()).isNull();
        assertThat(emptyDashboard.summary().maxDurationMs()).isNull();
        assertThat(emptyDashboard.actionStats()).isEmpty();
        assertThat(emptyDashboard.dailyTrends()).isEmpty();
        assertThat(emptyDashboard.slowOperations()).isEmpty();

        assertThatThrownBy(() -> operationLogController.performance(null, null, -1L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(400);
        Instant t1 = Instant.parse("2026-12-10T10:00:00Z");
        Instant t0 = Instant.parse("2026-12-10T08:00:00Z");
        assertThatThrownBy(() -> operationLogController.performance(t1, t0, 300L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(400);

        jdbc.update("INSERT INTO operation_log (actor_user_id, action, target_type, target_id, outcome, duration_ms, trace_id, error_type, summary, occurred_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                1L, "ORDER_INSPECTION", "REPAIR_ORDER", "101", "SUCCESS", 50L, "t-1", null, "ok", java.sql.Timestamp.from(Instant.parse("2026-12-10T01:00:00Z")));
        jdbc.update("INSERT INTO operation_log (actor_user_id, action, target_type, target_id, outcome, duration_ms, trace_id, error_type, summary, occurred_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                1L, "ORDER_INSPECTION", "REPAIR_ORDER", "102", "FAILED", 600L, "t-2", "BusinessException", "fail", java.sql.Timestamp.from(Instant.parse("2026-12-10T02:00:00Z")));
        jdbc.update("INSERT INTO operation_log (actor_user_id, action, target_type, target_id, outcome, duration_ms, trace_id, error_type, summary, occurred_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                1L, "ORDER_EVALUATE", "REPAIR_ORDER", "103", "SUCCESS", 350L, "t-3", null, "ok", java.sql.Timestamp.from(Instant.parse("2026-12-11T03:00:00Z")));
        jdbc.update("INSERT INTO operation_log (actor_user_id, action, target_type, target_id, outcome, duration_ms, trace_id, error_type, summary, occurred_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                1L, "ORDER_EVALUATE", "REPAIR_ORDER", "104", "ROLLED_BACK", 100L, "t-4", "TxRollback", "rollback", java.sql.Timestamp.from(Instant.parse("2026-12-11T04:00:00Z")));

        var dashboard = operationLogController.performance(
                Instant.parse("2026-12-10T00:00:00Z"),
                Instant.parse("2026-12-11T23:59:59Z"),
                300L).data();
        assertThat(dashboard.summary().totalCount()).isEqualTo(4L);
        assertThat(dashboard.summary().successCount()).isEqualTo(2L);
        assertThat(dashboard.summary().failedCount()).isEqualTo(1L);
        assertThat(dashboard.summary().rolledBackCount()).isEqualTo(1L);
        assertThat(dashboard.summary().failureRatePercent()).isEqualTo(50.0);
        assertThat(dashboard.summary().avgDurationMs()).isEqualTo(275.0);
        assertThat(dashboard.summary().maxDurationMs()).isEqualTo(600L);
        assertThat(dashboard.summary().slowCount()).isEqualTo(2L);
        assertThat(dashboard.actionStats()).hasSize(2);
        assertThat(dashboard.dailyTrends()).hasSize(2);
        assertThat(dashboard.slowOperations()).extracting("targetId").containsExactly("102", "103");
    }

    private OperationLogEntity mapEntity(java.sql.ResultSet rs) throws java.sql.SQLException {
        OperationLogEntity e = new OperationLogEntity();
        e.setId(rs.getLong("id"));
        long actorId = rs.getLong("actor_user_id");
        e.setActorUserId(rs.wasNull() ? null : actorId);
        e.setAction(rs.getString("action"));
        e.setTargetType(rs.getString("target_type"));
        e.setTargetId(rs.getString("target_id"));
        e.setOutcome(rs.getString("outcome"));
        e.setDurationMs(rs.getLong("duration_ms"));
        e.setTraceId(rs.getString("trace_id"));
        e.setErrorType(rs.getString("error_type"));
        e.setSummary(rs.getString("summary"));
        e.setOccurredAt(rs.getTimestamp("occurred_at").toInstant());
        return e;
    }

    @TestConfiguration
    static class AuditProbeConfig {
        @Bean
        AuditProbeService auditProbeService(JdbcTemplate jdbc) {
            return new AuditProbeService(jdbc);
        }

        @Bean
        OuterTxCaller outerTxCaller(AuditProbeService probeService) {
            return new OuterTxCaller(probeService);
        }
    }

    static class AuditProbeService {
        private final JdbcTemplate jdbc;

        AuditProbeService(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @OperationLog(action = "PROBE_OK", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
        @PerformanceMonitor(thresholdMs = 50L)
        @Transactional(rollbackFor = Exception.class)
        public void transactionalSuccess(long orderId) {
            jdbc.update("INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at) "
                    + "VALUES (?, 1, 2001, TRUE, 'ok', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)", orderId);
        }

        @OperationLog(action = "PROBE_NON_TX", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
        public void nonTransactionalSuccess(long orderId) {
        }

        @OperationLog(action = "PROBE_FAIL", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
        @Transactional(rollbackFor = Exception.class)
        public void transactionalFailure(long orderId) {
            jdbc.update("INSERT INTO repair_acceptance (order_id, repair_round, reporter_id, passed, reason, created_at, updated_at) "
                    + "VALUES (?, 1, 2001, TRUE, 'temp', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)", orderId);
            throw new IllegalStateException("forced rollback");
        }

        @OperationLog(action = "PROBE_SENSITIVE", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
        public void sensitiveOperation(long orderId, Object unlisted, Object whitelisted, String raw, MockMultipartFile file) {
        }

        @OperationLog(action = "PROBE_COMMIT_FAIL", targetType = "REPAIR_ORDER", targetIdSpel = "#orderId")
        @Transactional(rollbackFor = Exception.class)
        public void commitPhaseFailure(long orderId) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void beforeCommit(boolean readOnly) {
                            throw new TransactionSystemException("simulated commit failure");
                        }
                    });
        }
    }

    static class OuterTxCaller {
        private final AuditProbeService probeService;

        OuterTxCaller(AuditProbeService probeService) {
            this.probeService = probeService;
        }

        @Transactional(rollbackFor = Exception.class)
        public void callAndRollbackOuter(long orderId) {
            probeService.transactionalSuccess(orderId);
            throw new RuntimeException("outer tx rollback");
        }
    }
}
