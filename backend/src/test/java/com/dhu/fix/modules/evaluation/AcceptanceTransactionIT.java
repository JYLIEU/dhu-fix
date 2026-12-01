package com.dhu.fix.modules.evaluation;

import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.evaluation.contracts.EvaluationQueryService;
import com.dhu.fix.modules.evaluation.contracts.WorkerQualitySummary;
import com.dhu.fix.modules.evaluation.controller.EvaluationController;
import com.dhu.fix.modules.evaluation.dto.EvaluationSubmitRequest;
import com.dhu.fix.modules.evaluation.dto.InspectionSubmitRequest;
import com.dhu.fix.modules.evaluation.vo.AcceptanceRecordVO;
import com.dhu.fix.modules.evaluation.vo.EvaluationVO;
import com.dhu.fix.modules.stub.InMemoryWorkOrderStub;
import com.dhu.fix.modules.stub.InMemoryWorkOrderStub.StubOrder;
import com.dhu.fix.modules.stub.M4ActiveProfilesResolver;
import com.dhu.fix.modules.stub.M4TestSupportConfig;
import com.dhu.fix.modules.stub.TestIdentityStub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * E08/E09：验收、返修共享事务原子性、多轮返修历史、独立评价及质量分计算集成测试。
 */
@SpringBootTest(properties = "dhu-fix.m4.scheduling.enabled=false")
@ActiveProfiles(resolver = M4ActiveProfilesResolver.class)
@Import(M4TestSupportConfig.class)
class AcceptanceTransactionIT {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EvaluationController evaluationController;
    @Autowired
    private EvaluationQueryService evaluationQueryService;
    @Autowired
    private TestIdentityStub identityStub;
    @Autowired
    private InMemoryWorkOrderStub workOrderStub;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM repair_evaluation");
        jdbc.update("DELETE FROM repair_acceptance");
        jdbc.update("DELETE FROM operation_log");
        workOrderStub.clear();
        identityStub.clear();
        identityStub.registerWorker(101L, 3001L);
        identityStub.setActor(2001L, RoleCodes.REPORTER);
    }

    @Test
    void shouldRejectUnauthorizedOrInvalidInspectionRequests() {
        workOrderStub.saveOrder(new StubOrder(10L, 2001L, 101L, "TO_ACCEPT", 3L, 1));

        // 1. 非报修人验收 -> 403
        identityStub.setActor(9999L, RoleCodes.REPORTER);
        assertThatThrownBy(() -> evaluationController.submitInspection(
                10L, new InspectionSubmitRequest(3L, true, "ok")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        // 2. 返修不填原因 -> 400
        identityStub.setActor(2001L, RoleCodes.REPORTER);
        assertThatThrownBy(() -> evaluationController.submitInspection(
                10L, new InspectionSubmitRequest(3L, false, "   ")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(400);

        // 3. 版本过期 -> 409
        assertThatThrownBy(() -> evaluationController.submitInspection(
                10L, new InspectionSubmitRequest(2L, true, "ok")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        // 4. 非 TO_ACCEPT 状态 -> 409
        workOrderStub.saveOrder(new StubOrder(11L, 2001L, 101L, "PROCESSING", 1L, 1));
        assertThatThrownBy(() -> evaluationController.submitInspection(
                11L, new InspectionSubmitRequest(1L, true, "ok")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }

    @Test
    void shouldRollbackAcceptanceAndRecordAuditRolledBackWhenM2TransitionFails() {
        workOrderStub.saveOrder(new StubOrder(12L, 2001L, 101L, "TO_ACCEPT", 3L, 1));
        workOrderStub.setFailTransition(true);

        assertThatThrownBy(() -> evaluationController.submitInspection(
                12L, new InspectionSubmitRequest(3L, false, "仍漏水")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(500);

        Long accCount = jdbc.queryForObject("SELECT COUNT(1) FROM repair_acceptance WHERE order_id = 12", Long.class);
        assertThat(accCount).isZero();
        String auditOutcome = jdbc.queryForObject(
                "SELECT outcome FROM operation_log WHERE action = 'ORDER_INSPECTION' AND target_id = '12' ORDER BY id DESC LIMIT 1",
                String.class);
        assertThat(auditOutcome).isEqualTo("ROLLED_BACK");
    }

    @Test
    void shouldSupportReworkHistoryThenPassWithoutBlockingCloseAndEvaluateOnce() {
        StubOrder order = new StubOrder(13L, 2001L, 101L, "TO_ACCEPT", 3L, 1);
        workOrderStub.saveOrder(order);

        // 第1轮验收不通过 -> REWORK
        AcceptanceRecordVO r1 = evaluationController.submitInspection(
                13L, new InspectionSubmitRequest(3L, false, "阀门仍有渗水")).data();
        assertThat(r1.passed()).isFalse();
        assertThat(r1.repairRound()).isEqualTo(1);
        assertThat(workOrderStub.getOrder(13L).status).isEqualTo("REWORK");

        // 模拟第2轮修复后回到 TO_ACCEPT
        synchronized (order) {
            order.status = "TO_ACCEPT";
            order.repairRound = 2;
            order.version = 6L;
        }

        // 未评价时查询返回 200 + data: null
        assertThat(evaluationController.getEvaluation(13L).data()).isNull();

        // 第2轮验收通过 -> COMPLETED（不评价直接闭环）
        AcceptanceRecordVO r2 = evaluationController.submitInspection(
                13L, new InspectionSubmitRequest(6L, true, "已修好")).data();
        assertThat(r2.passed()).isTrue();
        assertThat(r2.repairRound()).isEqualTo(2);
        assertThat(workOrderStub.getOrder(13L).status).isEqualTo("COMPLETED");

        // 重复提交第2轮验收 -> 409
        synchronized (order) {
            order.status = "TO_ACCEPT";
            order.version = 7L;
        }
        assertThatThrownBy(() -> evaluationController.submitInspection(
                13L, new InspectionSubmitRequest(7L, true, "dup")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        synchronized (order) {
            order.status = "COMPLETED";
        }
        List<AcceptanceRecordVO> history = evaluationController.listAcceptances(13L).data();
        assertThat(history).hasSize(2);
        assertThat(history).extracting(AcceptanceRecordVO::repairRound).containsExactly(1, 2);

        // 提交一次五星评价
        EvaluationVO eval = evaluationController.submitEvaluation(
                13L, new EvaluationSubmitRequest(5, 4, 5, "响应快")).data();
        assertThat(eval.workerId()).isEqualTo(101L);
        assertThat(eval.avgScore()).isEqualTo(4.67);
        assertThat(evaluationController.getEvaluation(13L).data()).isNotNull();

        // 重复评价 -> 409
        assertThatThrownBy(() -> evaluationController.submitEvaluation(
                13L, new EvaluationSubmitRequest(5, 5, 5, "dup")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        // 无关用户查询验收历史与评价 -> 403
        identityStub.setActor(8888L, RoleCodes.REPORTER);
        assertThatThrownBy(() -> evaluationController.listAcceptances(13L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
        assertThatThrownBy(() -> evaluationController.getEvaluation(13L))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
        identityStub.setActor(2001L, RoleCodes.REPORTER);
    }

    @Test
    void shouldComputeWorkerQualityScoreAndEmptySummaryWhenNoEvaluations() {
        assertThat(evaluationQueryService.workerQuality(999L)).isEqualTo(OptionalInt.empty());
        WorkerQualitySummary emptySummary = evaluationQueryService.workerQualitySummary(999L);
        assertThat(emptySummary.qualityScore()).isEmpty();
        assertThat(emptySummary.validEvaluationCount()).isZero();

        StubOrder o1 = new StubOrder(21L, 2001L, 101L, "COMPLETED", 2L, 1);
        StubOrder o2 = new StubOrder(22L, 2001L, 101L, "COMPLETED", 2L, 1);
        workOrderStub.saveOrder(o1);
        workOrderStub.saveOrder(o2);

        evaluationController.submitEvaluation(21L, new EvaluationSubmitRequest(5, 5, 5, "极好"));
        evaluationController.submitEvaluation(22L, new EvaluationSubmitRequest(4, 4, 4, "良好"));

        WorkerQualitySummary summary = evaluationQueryService.workerQualitySummary(101L);
        assertThat(summary.validEvaluationCount()).isEqualTo(2L);
        assertThat(summary.qualityScore()).isEqualTo(OptionalInt.of(90));
        assertThat(evaluationQueryService.workerQuality(101L)).isEqualTo(OptionalInt.of(90));
    }
}
