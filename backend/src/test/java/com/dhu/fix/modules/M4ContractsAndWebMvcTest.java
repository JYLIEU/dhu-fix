package com.dhu.fix.modules;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.exception.GlobalExceptionHandler;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.analytics.controller.AnalyticsController;
import com.dhu.fix.modules.analytics.service.AnalyticsService;
import com.dhu.fix.modules.analytics.vo.OverviewStatisticsVO;
import com.dhu.fix.modules.audit.controller.OperationLogController;
import com.dhu.fix.modules.audit.dto.OperationLogQuery;
import com.dhu.fix.modules.audit.service.OperationLogQueryService;
import com.dhu.fix.modules.audit.vo.OperationLogVO;
import com.dhu.fix.modules.audit.vo.PerformanceDashboardVO;
import com.dhu.fix.modules.audit.vo.PerformanceSummaryVO;
import com.dhu.fix.modules.evaluation.controller.EvaluationController;
import com.dhu.fix.modules.evaluation.entity.OrderAttachmentRow;
import com.dhu.fix.modules.evaluation.mapper.RepairAcceptanceMapper;
import com.dhu.fix.modules.evaluation.mapper.RepairEvaluationMapper;
import com.dhu.fix.modules.evaluation.service.AcceptanceService;
import com.dhu.fix.modules.evaluation.service.EvaluationService;
import com.dhu.fix.modules.evaluation.service.impl.AcceptanceServiceImpl;
import com.dhu.fix.modules.evaluation.service.impl.EvaluationServiceImpl;
import com.dhu.fix.modules.evaluation.spi.WorkOrderLifecycleGateway;
import com.dhu.fix.modules.evaluation.vo.QualityAttachmentVO;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.maintenance.contracts.MaintenanceQueryService;
import com.dhu.fix.modules.evaluation.vo.QualityRepairRecordVO;
import com.dhu.fix.modules.notification.contracts.NotificationCommand;
import com.dhu.fix.modules.notification.contracts.NotificationService;
import com.dhu.fix.modules.notification.controller.NotificationController;
import com.dhu.fix.modules.notification.mapper.NotificationMapper;
import com.dhu.fix.modules.notification.service.NotificationQueryService;
import com.dhu.fix.modules.notification.service.UrgeService;
import com.dhu.fix.modules.notification.service.impl.NotificationPersistenceWriter;
import com.dhu.fix.modules.notification.service.impl.NotificationServiceImpl;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.notification.vo.NotificationBatchReadVO;
import com.dhu.fix.modules.notification.vo.NotificationVO;
import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.sla.contracts.SlaRuleService;
import com.dhu.fix.modules.sla.controller.SlaAdminController;
import com.dhu.fix.modules.sla.entity.SlaRule;
import com.dhu.fix.modules.sla.mapper.SlaRuleMapper;
import com.dhu.fix.modules.sla.service.SlaAdminService;
import com.dhu.fix.modules.sla.service.impl.SlaRuleServiceImpl;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M4 对外契约边界校验、空操作者保护及五大 Controller 的 Standalone MockMvc 契约测试。
 */
class M4ContractsAndWebMvcTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-10T08:00:00Z"), ZoneOffset.UTC);

    private ActorAccessor actorAccessor;
    private OperationLogQueryService operationLogQueryService;
    private SlaAdminService slaAdminService;
    private NotificationQueryService notificationQueryService;
    private UrgeService urgeService;
    private AnalyticsService analyticsService;
    private AcceptanceService acceptanceService;
    private EvaluationService evaluationService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        actorAccessor = mock(ActorAccessor.class);
        when(actorAccessor.requireActor()).thenReturn(new Actor(1L, Set.of(RoleCodes.SYS_ADMIN), false));

        operationLogQueryService = mock(OperationLogQueryService.class);
        slaAdminService = mock(SlaAdminService.class);
        notificationQueryService = mock(NotificationQueryService.class);
        urgeService = mock(UrgeService.class);
        analyticsService = mock(AnalyticsService.class);
        acceptanceService = mock(AcceptanceService.class);
        evaluationService = mock(EvaluationService.class);

        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new OperationLogController(actorAccessor, operationLogQueryService),
                        new SlaAdminController(actorAccessor, slaAdminService),
                        new NotificationController(actorAccessor, notificationQueryService, urgeService),
                        new AnalyticsController(actorAccessor, analyticsService),
                        new EvaluationController(actorAccessor, acceptanceService, evaluationService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(
                        new ByteArrayHttpMessageConverter(),
                        new MappingJackson2HttpMessageConverter(mapper)
                )
                .build();
    }

    @Test
    void slaRuleResolveShouldRejectInvalidArgumentsAndResolveDeadline() {
        SlaRuleMapper slaRuleMapper = mock(SlaRuleMapper.class);
        SlaRuleService service = new SlaRuleServiceImpl(slaRuleMapper, FIXED_CLOCK);
        Instant start = Instant.parse("2026-12-10T08:00:00Z");

        assertThatThrownBy(() -> service.resolve(null, "ACCEPT", start))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.resolve("  ", "ACCEPT", start))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.resolve("URGENT", null, start))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.resolve("URGENT", "UNKNOWN", start))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.resolve("URGENT", "ACCEPT", null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(slaRuleMapper);

        SlaRule urgent = new SlaRule();
        urgent.setPriority("URGENT");
        urgent.setVersion(2);
        urgent.setAcceptMinutes(15);
        urgent.setRepairMinutes(120);
        when(slaRuleMapper.selectLatestEnabledByPriority("URGENT")).thenReturn(urgent);

        SlaDeadline accept = service.resolve("URGENT", "ACCEPT", start);
        assertThat(accept.ruleVersion()).isEqualTo(2);
        assertThat(accept.deadline()).isEqualTo(Instant.parse("2026-12-10T08:15:00Z"));

        SlaDeadline repair = service.resolve("URGENT", "REPAIR", start);
        assertThat(repair.ruleVersion()).isEqualTo(2);
        assertThat(repair.deadline()).isEqualTo(Instant.parse("2026-12-10T10:00:00Z"));
    }

    @Test
    void notificationPublishShouldRejectNullOrBlankFieldsBeforeTouchingPersistence() {
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        NotificationPersistenceWriter writer = mock(NotificationPersistenceWriter.class);
        NotificationMapper notificationMapper = mock(NotificationMapper.class);
        NotificationService service = new NotificationServiceImpl(publisher, writer, notificationMapper, FIXED_CLOCK);

        assertThatThrownBy(() -> service.publish(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.publish(new NotificationCommand("  ", 10L, 1L, "ORDER_PROGRESS", "msg")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.publish(new NotificationCommand("k:1", 10L, 1L, "", "msg")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.publish(new NotificationCommand("k:1", 10L, 1L, "ORDER_PROGRESS", "  ")))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(publisher, writer, notificationMapper);

        NotificationCommand valid = new NotificationCommand("order:1:v2:ACCEPT", 10L, 1L, "ORDER_PROGRESS", "ok");
        service.publish(valid);
        verify(writer).persistIdempotently(valid);
    }

    @Test
    @SuppressWarnings("unchecked")
    void acceptanceAndEvaluationReadMethodsShouldRequireActorBeforeGatewayCheck() {
        ObjectProvider<WorkOrderLifecycleGateway> emptyLifecycle = mock(ObjectProvider.class);
        when(emptyLifecycle.getIfAvailable()).thenReturn(null);
        ObjectProvider<WorkOrderService> emptyWorkOrder = mock(ObjectProvider.class);
        ObjectProvider<IdentityDirectoryGateway> emptyDirectory = mock(ObjectProvider.class);
        ObjectProvider<NotificationService> emptyNotification = mock(ObjectProvider.class);

        AcceptanceServiceImpl acceptanceImpl = new AcceptanceServiceImpl(
                emptyLifecycle, emptyWorkOrder, emptyDirectory, emptyNotification,
                mock(RepairAcceptanceMapper.class), FIXED_CLOCK);
        EvaluationServiceImpl evaluationImpl = new EvaluationServiceImpl(
                emptyLifecycle, mock(RepairEvaluationMapper.class), FIXED_CLOCK);

        Actor anonymous = new Actor(null, Set.of(), false);
        assertThatThrownBy(() -> acceptanceImpl.listAcceptances(1L, null))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(401);
        assertThatThrownBy(() -> acceptanceImpl.listAcceptances(1L, anonymous))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(401);
        assertThatThrownBy(() -> evaluationImpl.getEvaluation(1L, null))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(401);
        assertThatThrownBy(() -> evaluationImpl.getEvaluation(1L, anonymous))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(401);
    }

    @Test
    void operationLogsControllerShouldBindQueryAndReturnPage() throws Exception {
        when(operationLogQueryService.query(any(), any())).thenReturn(PageResult.of(
                List.of(new OperationLogVO(
                        1L, 2001L, "ORDER_INSPECTION", "REPAIR_ORDER", "10",
                        "SUCCESS", 18L, "trace-1", null, "ok", Instant.parse("2026-12-10T08:00:00Z")
                )),
                1L, 1L, 10L
        ));

        mockMvc.perform(get("/api/admin/operation-logs")
                        .param("actorUserId", "2001")
                        .param("action", "ORDER_INSPECTION")
                        .param("outcome", "SUCCESS")
                        .param("startTime", "2026-12-10T00:00:00Z")
                        .param("endTime", "2026-12-10T23:59:59Z")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].action").value("ORDER_INSPECTION"));

        verify(operationLogQueryService).query(
                eq(new OperationLogQuery(
                        2001L, "ORDER_INSPECTION", "SUCCESS", null,
                        Instant.parse("2026-12-10T00:00:00Z"),
                        Instant.parse("2026-12-10T23:59:59Z"),
                        1, 10)),
                any()
        );
    }

    @Test
    void operationLogsControllerShouldBindPerformanceQuery() throws Exception {
        var dashboard = new PerformanceDashboardVO(
                250L,
                new PerformanceSummaryVO(4L, 3L, 1L, 0L, 25.0, 120.5, 420L, 1L),
                List.of(),
                List.of(),
                List.of()
        );
        when(operationLogQueryService.getPerformanceDashboard(
                eq(Instant.parse("2026-12-10T00:00:00Z")),
                eq(Instant.parse("2026-12-10T23:59:59Z")),
                eq(250L),
                any()))
                .thenReturn(dashboard);

        mockMvc.perform(get("/api/admin/operation-logs/performance")
                        .param("startTime", "2026-12-10T00:00:00Z")
                        .param("endTime", "2026-12-10T23:59:59Z")
                        .param("slowThresholdMs", "250"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.slowThresholdMs").value(250))
                .andExpect(jsonPath("$.data.summary.totalCount").value(4))
                .andExpect(jsonPath("$.data.summary.slowCount").value(1));
    }

    @Test
    void slaAdminControllerShouldValidatePutBody() throws Exception {
        mockMvc.perform(put("/api/admin/sla-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"priority\":\"INVALID\",\"acceptMinutes\":0,\"repairMinutes\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(slaAdminService);
    }

    @Test
    void notificationControllerShouldReturnUnreadCountAndMarkRead() throws Exception {
        when(notificationQueryService.countMyUnread(any())).thenReturn(3L);
        when(notificationQueryService.markRead(eq(10L), any())).thenReturn(
                new NotificationVO(
                        10L, 1L, 99L, "order:99:v2:ACCEPT", "ORDER_PROGRESS",
                        "已验收", true, Instant.parse("2026-12-10T08:01:00Z"), Instant.parse("2026-12-10T08:00:00Z")
                ));

        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.unreadCount").value(3));

        mockMvc.perform(patch("/api/notifications/10/read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.read").value(true));

        when(notificationQueryService.markBatchRead(eq(List.of(10L, 11L)), any()))
                .thenReturn(new NotificationBatchReadVO(2, 1L));
        when(notificationQueryService.markAllRead(any()))
                .thenReturn(new NotificationBatchReadVO(1, 0L));

        mockMvc.perform(patch("/api/notifications/read-batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(patch("/api/notifications/read-batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[10,11]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.updatedCount").value(2))
                .andExpect(jsonPath("$.data.unreadCount").value(1));

        mockMvc.perform(patch("/api/notifications/read-all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.updatedCount").value(1))
                .andExpect(jsonPath("$.data.unreadCount").value(0));
    }

    @Test
    void notificationCreatedAtSerializesAsUtcIsoAcrossJvmTimeZones() throws Exception {
        Instant releaseUtc = Instant.parse("2026-12-16T09:26:56Z");
        Instant reassignUtc = Instant.parse("2026-12-16T07:11:31Z");
        when(notificationQueryService.listMyNotifications(any(), any())).thenReturn(PageResult.of(List.of(
                new NotificationVO(1L, 4L, 34L, "order:34:v3:REQUEUE_TIMEOUT", "ORDER_PROGRESS",
                        "原任务解除", false, null, releaseUtc, false, null, false),
                new NotificationVO(2L, 4L, 34L, "sla:reassigned:34:2:4:ACCEPT_TIMEOUT", "SLA_ALERT",
                        "自动改派", false, null, reassignUtc, true, "ASSIGNED", true)
        ), 2L, 1, 20));

        java.util.TimeZone originalTz = java.util.TimeZone.getDefault();
        try {
            for (String tzId : List.of("America/Los_Angeles", "UTC", "Asia/Shanghai")) {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(tzId));
                ObjectMapper mapper = new ObjectMapper().findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
                mapper.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                MockMvc tzMvc = MockMvcBuilders.standaloneSetup(
                                new NotificationController(actorAccessor, notificationQueryService, urgeService))
                        .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
                        .build();
                tzMvc.perform(get("/api/notifications"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.records[0].createdAt").value("2026-12-16T09:26:56Z"))
                        .andExpect(jsonPath("$.data.records[1].createdAt").value("2026-12-16T07:11:31Z"));
            }
        } finally {
            java.util.TimeZone.setDefault(originalTz);
        }
    }

    @Test
    void analyticsControllerShouldBindDatesAndExportCsvWithBom() throws Exception {
        when(analyticsService.getOverview(
                eq(LocalDate.of(2026, 12, 1)),
                eq(LocalDate.of(2026, 12, 7)),
                eq(1L),
                eq(2L),
                any()
        )).thenReturn(new OverviewStatisticsVO(
                8L, 4L, 6L,
                new BigDecimal("66.67"), new BigDecimal("83.33"),
                34.17, 152.00,
                new BigDecimal("81.82"), 11L, 11L, new BigDecimal("25.00"),
                4.00, 3L, new BigDecimal("175.00"), List.of(),
                1L, 1L, 0L, 0L, 1L, 1L, List.of()
        ));
        when(analyticsService.exportOverviewCsv(any(), any(), any(), any(), any()))
                .thenReturn("\uFEFF指标名称,指标值\n报修总量,8\n");

        mockMvc.perform(get("/api/statistics/overview")
                        .param("startDate", "2026-12-01")
                        .param("endDate", "2026-12-07")
                        .param("campusId", "1")
                        .param("categoryId", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.totalOrders").value(8))
                .andExpect(jsonPath("$.data.pendingOrders").value(1))
                .andExpect(jsonPath("$.data.processingOrders").value(1));

        byte[] csvBytes = mockMvc.perform(get("/api/statistics/export"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("text/csv")))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("dhu-fix-statistics.csv")))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        String csvText = new String(csvBytes, StandardCharsets.UTF_8);
        assertThat(csvText).startsWith("\uFEFF指标名称,指标值");
    }

    @Test
    void evaluationControllerShouldReturn200NullWhenUnratedAnd400OnInvalidScore() throws Exception {
        when(evaluationService.getEvaluation(eq(13L), any())).thenReturn(null);

        mockMvc.perform(get("/api/orders/13/evaluation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").doesNotExist());

        mockMvc.perform(post("/api/orders/13/evaluation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"speedScore\":6,\"attitudeScore\":5,\"qualityScore\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(acceptanceService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void qualityContextEndpointsAndAttachmentAuthorizationShouldPreserveHonestStatus() throws Exception {
        when(acceptanceService.listRepairRecords(eq(15L), any())).thenReturn(List.of(
                new QualityRepairRecordVO(100L, 1, 1001L, "COMPLETED", "漏水", "更换垫片",
                        Instant.parse("2026-12-10T06:00:00Z"), Instant.parse("2026-12-10T07:00:00Z"), "维修员甲")
        ));
        when(acceptanceService.listOrderAttachments(eq(15L), any())).thenReturn(List.of(
                new QualityAttachmentVO(1L, 15L, 501L, 1, "REPAIR_BEFORE",
                        Instant.parse("2026-12-10T06:10:00Z"), null, "BLOCKED_503", "工单附件授权服务尚未接入"),
                new QualityAttachmentVO(2L, 15L, 502L, 1, "REPAIR_AFTER",
                        Instant.parse("2026-12-10T06:50:00Z"), "/api/files/502/content", "READY", null)
        ));

        mockMvc.perform(get("/api/orders/15/repair-records"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].repairRound").value(1))
                .andExpect(jsonPath("$.data[0].workerId").value(1001))
                .andExpect(jsonPath("$.data[0].workerName").value("维修员甲"))
                .andExpect(jsonPath("$.data[0].progress").value("COMPLETED"));

        mockMvc.perform(get("/api/orders/15/quality-attachments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].accessStatus").value("BLOCKED_503"))
                .andExpect(jsonPath("$.data[0].accessUrl").doesNotExist())
                .andExpect(jsonPath("$.data[1].accessStatus").value("READY"))
                .andExpect(jsonPath("$.data[1].accessUrl").value("/api/files/502/content"));

        ObjectProvider<WorkOrderLifecycleGateway> lifecycleProvider = mock(ObjectProvider.class);
        WorkOrderLifecycleGateway lifecycle = mock(WorkOrderLifecycleGateway.class);
        when(lifecycleProvider.getIfAvailable()).thenReturn(lifecycle);
        when(lifecycle.requireVisible(eq(15L), any())).thenReturn(new OrderSnapshot(
                15L, 101L, 1001L, 1L, 1L, "NORMAL", "TO_ACCEPT", 1L, 1, null
        ));
        ObjectProvider<FileStorageService> fileStorageProvider = mock(ObjectProvider.class);
        FileStorageService fileStorage = mock(FileStorageService.class);
        when(fileStorageProvider.getIfAvailable()).thenReturn(fileStorage);
        ObjectProvider<MaintenanceQueryService> maintenanceProvider = mock(ObjectProvider.class);
        RepairAcceptanceMapper mapper = mock(RepairAcceptanceMapper.class);

        OrderAttachmentRow r1 = new OrderAttachmentRow();
        r1.setId(1L);
        r1.setOrderId(15L);
        r1.setFileId(501L);
        r1.setRepairRound(1);
        r1.setType("REPAIR_BEFORE");
        r1.setCreatedAt(Instant.parse("2026-12-10T06:10:00Z"));

        OrderAttachmentRow r2 = new OrderAttachmentRow();
        r2.setId(2L);
        r2.setOrderId(15L);
        r2.setFileId(502L);
        r2.setRepairRound(1);
        r2.setType("REPAIR_AFTER");
        r2.setCreatedAt(Instant.parse("2026-12-10T06:50:00Z"));

        OrderAttachmentRow r3 = new OrderAttachmentRow();
        r3.setId(3L);
        r3.setOrderId(15L);
        r3.setFileId(503L);
        r3.setRepairRound(2);
        r3.setType("RESULT");
        r3.setCreatedAt(Instant.parse("2026-12-10T07:10:00Z"));

        when(mapper.selectOrderAttachmentsByOrderId(15L)).thenReturn(List.of(r1, r2, r3));
        when(fileStorage.accessUrl(eq(501L), any())).thenThrow(new BusinessException(503, "工单附件授权服务尚未接入"));
        when(fileStorage.accessUrl(eq(502L), any())).thenReturn("/api/files/502/content");
        when(fileStorage.accessUrl(eq(503L), any())).thenThrow(new IllegalStateException("storage IO error"));

        AcceptanceServiceImpl impl = new AcceptanceServiceImpl(
                lifecycleProvider, mock(ObjectProvider.class), mock(ObjectProvider.class),
                mock(ObjectProvider.class), maintenanceProvider, fileStorageProvider, mapper, FIXED_CLOCK
        );
        List<QualityAttachmentVO> attachments = impl.listOrderAttachments(15L, new Actor(101L, Set.of(RoleCodes.REPORTER), false));
        assertThat(attachments).hasSize(3);
        assertThat(attachments.get(0).accessStatus()).isEqualTo("BLOCKED_503");
        assertThat(attachments.get(0).accessUrl()).isNull();
        assertThat(attachments.get(1).accessStatus()).isEqualTo("READY");
        assertThat(attachments.get(1).accessUrl()).isEqualTo("/api/files/502/content");
        assertThat(attachments.get(2).accessStatus()).isEqualTo("UNAVAILABLE");
        assertThat(attachments.get(2).accessUrl()).isNull();

        when(fileStorageProvider.getIfAvailable()).thenReturn(null);
        List<QualityAttachmentVO> degraded = impl.listOrderAttachments(15L, new Actor(101L, Set.of(RoleCodes.REPORTER), false));
        assertThat(degraded).allSatisfy(att -> {
            assertThat(att.accessStatus()).isEqualTo("UNAVAILABLE");
            assertThat(att.accessUrl()).isNull();
        });
    }
}
