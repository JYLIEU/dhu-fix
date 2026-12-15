package com.dhu.fix.modules.evaluation;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.evaluation.mapper.RepairAcceptanceMapper;
import com.dhu.fix.modules.evaluation.service.impl.AcceptanceServiceImpl;
import com.dhu.fix.modules.evaluation.service.impl.QualityOrderAccessGuard;
import com.dhu.fix.modules.evaluation.spi.WorkOrderLifecycleGateway;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.maintenance.contracts.MaintenanceQueryService;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.sla.spi.SlaOrderCandidate;
import com.dhu.fix.modules.sla.spi.SlaOrderQueryGateway;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * R4-M4-03：M4 质量接口校区 Fail-Closed 权限守卫单元测试。
 */
@SuppressWarnings("unchecked")
class QualityOrderAccessGuardTest {

    private static final long ORDER_ID = 100L;
    private static final long REPORTER_ID = 101L;
    private static final long WORKER_PROFILE_ID = 1001L;
    private static final long WORKER_USER_ID = 201L;
    private static final long CAMPUS_ID = 3L;
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-10T08:00:00Z"), ZoneOffset.UTC);

    private ObjectProvider<WorkOrderLifecycleGateway> lifecycleProvider;
    private ObjectProvider<IdentityDirectoryGateway> directoryProvider;
    private ObjectProvider<SlaOrderQueryGateway> slaOrderQueryProvider;
    private WorkOrderLifecycleGateway lifecycle;
    private IdentityDirectoryGateway directory;
    private SlaOrderQueryGateway slaOrderQuery;
    private QualityOrderAccessGuard guard;

    private OrderSnapshot defaultSnapshot;

    @BeforeEach
    void setUp() {
        lifecycleProvider = mock(ObjectProvider.class);
        directoryProvider = mock(ObjectProvider.class);
        slaOrderQueryProvider = mock(ObjectProvider.class);
        lifecycle = mock(WorkOrderLifecycleGateway.class);
        directory = mock(IdentityDirectoryGateway.class);
        slaOrderQuery = mock(SlaOrderQueryGateway.class);

        when(lifecycleProvider.getIfAvailable()).thenReturn(lifecycle);
        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(slaOrderQueryProvider.getIfAvailable()).thenReturn(slaOrderQuery);

        defaultSnapshot = new OrderSnapshot(
                ORDER_ID, REPORTER_ID, WORKER_PROFILE_ID, 1L, 1L,
                "NORMAL", "TO_ACCEPT", 3L, 1, null
        );
        when(lifecycle.requireVisible(eq(ORDER_ID), any())).thenReturn(defaultSnapshot);
        when(directory.findUserIdByWorkerId(WORKER_PROFILE_ID)).thenReturn(OptionalLong.of(WORKER_USER_ID));
        when(slaOrderQuery.findByOrderId(ORDER_ID)).thenReturn(Optional.of(
                new SlaOrderCandidate(ORDER_ID, CAMPUS_ID, REPORTER_ID, WORKER_PROFILE_ID,
                        "TO_ACCEPT", 1, 3L, Instant.parse("2026-12-10T07:00:00Z"), null)
        ));

        guard = new QualityOrderAccessGuard(lifecycleProvider, directoryProvider, slaOrderQueryProvider);
    }

    @Test
    void shouldRejectNullOrUnauthenticatedActorWith401() {
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, null))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(401);
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, new Actor(null, Set.of(RoleCodes.REPORTER), false)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(401);
        verifyNoInteractions(lifecycle, directory, slaOrderQuery);
    }

    @Test
    void shouldFailClosed503WhenLifecycleGatewayMissing() {
        when(lifecycleProvider.getIfAvailable()).thenReturn(null);
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, new Actor(REPORTER_ID, Set.of(RoleCodes.REPORTER), false)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);
    }

    @Test
    void shouldAllowSystemAndSysAdminGloballyWithoutCampusCheck() {
        Actor sysActor = new Actor(0L, Set.of(), true);
        Actor sysAdmin = new Actor(301L, Set.of(RoleCodes.SYS_ADMIN), false);

        assertThat(guard.requireAccess(ORDER_ID, sysActor)).isEqualTo(defaultSnapshot);
        assertThat(guard.requireAccess(ORDER_ID, sysAdmin)).isEqualTo(defaultSnapshot);
        verifyNoInteractions(slaOrderQuery, directory);
    }

    @Test
    void shouldAllowReporterOwnerWithoutSlaOrderQueryGatewayAndRejectOtherReporter() {
        when(slaOrderQueryProvider.getIfAvailable()).thenReturn(null);
        Actor owner = new Actor(REPORTER_ID, Set.of(RoleCodes.REPORTER), false);
        assertThat(guard.requireAccess(ORDER_ID, owner)).isEqualTo(defaultSnapshot);

        Actor stranger = new Actor(999L, Set.of(RoleCodes.REPORTER), false);
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, stranger))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
    }

    @Test
    void shouldAllowAssignedWorkerAndRejectUnassignedOrFailClosed503OnDirectoryFailure() {
        Actor assignedWorker = new Actor(WORKER_USER_ID, Set.of(RoleCodes.WORKER), false);
        assertThat(guard.requireAccess(ORDER_ID, assignedWorker)).isEqualTo(defaultSnapshot);

        Actor otherWorker = new Actor(202L, Set.of(RoleCodes.WORKER), false);
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, otherWorker))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        when(directoryProvider.getIfAvailable()).thenReturn(null);
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, assignedWorker))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);

        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(directory.findUserIdByWorkerId(WORKER_PROFILE_ID)).thenThrow(new IllegalStateException("dir down"));
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, assignedWorker))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);
    }

    @Test
    void shouldEnforceCampusIsolationAndFailClosedForLogisticsAdmin() {
        Actor logistics = new Actor(302L, Set.of(RoleCodes.LOGISTICS_ADMIN), false);

        // 1. 命中授权校区 -> 放行
        when(directory.listCampusIds(302L)).thenReturn(List.of(CAMPUS_ID, 4L));
        assertThat(guard.requireAccess(ORDER_ID, logistics)).isEqualTo(defaultSnapshot);

        // 2. 跨校区 -> 403
        when(directory.listCampusIds(302L)).thenReturn(List.of(4L));
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, logistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        // 3. 无有效管辖校区（空列表 / null）-> 403
        when(directory.listCampusIds(302L)).thenReturn(List.of());
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, logistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        when(directory.listCampusIds(302L)).thenReturn(null);
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, logistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        // 4. 工单 campus_id <= 0 或找不到工单 -> 403
        when(directory.listCampusIds(302L)).thenReturn(List.of(CAMPUS_ID));
        when(slaOrderQuery.findByOrderId(ORDER_ID)).thenReturn(Optional.of(
                new SlaOrderCandidate(ORDER_ID, 0L, REPORTER_ID, WORKER_PROFILE_ID,
                        "TO_ACCEPT", 1, 3L, null, null)
        ));
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, logistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        when(slaOrderQuery.findByOrderId(ORDER_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, logistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        // 5. SlaOrderQueryGateway 缺失或抛异常 -> 503
        when(slaOrderQueryProvider.getIfAvailable()).thenReturn(null);
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, logistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);

        when(slaOrderQueryProvider.getIfAvailable()).thenReturn(slaOrderQuery);
        when(slaOrderQuery.findByOrderId(ORDER_ID)).thenThrow(new RuntimeException("db timeout"));
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, logistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);

        // 6. IdentityDirectoryGateway 缺失或抛异常 -> 503
        doReturn(Optional.of(
                new SlaOrderCandidate(ORDER_ID, CAMPUS_ID, REPORTER_ID, WORKER_PROFILE_ID,
                        "TO_ACCEPT", 1, 3L, null, null)
        )).when(slaOrderQuery).findByOrderId(ORDER_ID);
        when(directoryProvider.getIfAvailable()).thenReturn(null);
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, logistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);

        when(directoryProvider.getIfAvailable()).thenReturn(directory);
        when(directory.listCampusIds(302L)).thenThrow(new RuntimeException("m1 error"));
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, logistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(503);
    }

    @Test
    void shouldSupportMultiRolePersonalRelationWithoutWideningCrossCampusAccess() {
        when(directory.listCampusIds(REPORTER_ID)).thenReturn(List.of(99L));
        when(directory.listCampusIds(WORKER_USER_ID)).thenReturn(List.of(99L));
        when(directory.listCampusIds(888L)).thenReturn(List.of(CAMPUS_ID));

        // 兼具 REPORTER + LOGISTICS_ADMIN，是本人报修工单 -> 个人关系放行
        Actor reporterAndCrossLogistics = new Actor(REPORTER_ID, Set.of(RoleCodes.REPORTER, RoleCodes.LOGISTICS_ADMIN), false);
        assertThat(guard.requireAccess(ORDER_ID, reporterAndCrossLogistics)).isEqualTo(defaultSnapshot);

        // 兼具 REPORTER + LOGISTICS_ADMIN，既非本人也跨校区 -> 403
        Actor strangerAndCrossLogistics = new Actor(777L, Set.of(RoleCodes.REPORTER, RoleCodes.LOGISTICS_ADMIN), false);
        when(directory.listCampusIds(777L)).thenReturn(List.of(99L));
        assertThatThrownBy(() -> guard.requireAccess(ORDER_ID, strangerAndCrossLogistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);

        // 兼具 WORKER + LOGISTICS_ADMIN，是当前派工人员（即使管理其他校区）-> 个人关系放行
        Actor workerAndCrossLogistics = new Actor(WORKER_USER_ID, Set.of(RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN), false);
        assertThat(guard.requireAccess(ORDER_ID, workerAndCrossLogistics)).isEqualTo(defaultSnapshot);

        // 兼具 WORKER + LOGISTICS_ADMIN，非当前派工人员但具备工单所属校区 -> 按校区放行
        Actor otherWorkerInCampusLogistics = new Actor(888L, Set.of(RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN), false);
        assertThat(guard.requireAccess(ORDER_ID, otherWorkerInCampusLogistics)).isEqualTo(defaultSnapshot);
    }

    @Test
    void acceptanceServiceListRepairRecordsShouldEnforceGuardBeforeCallingMaintenanceQuery() {
        ObjectProvider<WorkOrderService> workOrderServiceProvider = mock(ObjectProvider.class);
        ObjectProvider<NotificationService> notificationProvider = mock(ObjectProvider.class);
        ObjectProvider<MaintenanceQueryService> maintenanceProvider = mock(ObjectProvider.class);
        MaintenanceQueryService maintenanceQuery = mock(MaintenanceQueryService.class);
        when(maintenanceProvider.getIfAvailable()).thenReturn(maintenanceQuery);
        ObjectProvider<FileStorageService> fileStorageProvider = mock(ObjectProvider.class);
        RepairAcceptanceMapper acceptanceMapper = mock(RepairAcceptanceMapper.class);

        AcceptanceServiceImpl service = new AcceptanceServiceImpl(
                lifecycleProvider, workOrderServiceProvider, directoryProvider,
                notificationProvider, maintenanceProvider, fileStorageProvider,
                acceptanceMapper, FIXED_CLOCK, guard
        );

        Actor crossCampusLogistics = new Actor(302L, Set.of(RoleCodes.LOGISTICS_ADMIN), false);
        when(directory.listCampusIds(302L)).thenReturn(List.of(4L));

        assertThatThrownBy(() -> service.listRepairRecords(ORDER_ID, crossCampusLogistics))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
        verifyNoInteractions(maintenanceQuery, acceptanceMapper);
    }
}
