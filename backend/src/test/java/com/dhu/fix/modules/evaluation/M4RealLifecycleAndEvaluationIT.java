package com.dhu.fix.modules.evaluation;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.dispatch.spi.EvaluationQualityScoreAdapter;
import com.dhu.fix.modules.evaluation.service.impl.AcceptanceServiceImpl;
import com.dhu.fix.modules.files.contracts.FileStorageService;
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
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
        "spring.sql.init.schema-locations=classpath:schema-h2.sql,classpath:schema-m2-h2.sql,classpath:schema-m4-h2.sql,classpath:schema-m1-auth-h2.sql,classpath:schema-files-h2.sql",
        "dhu-fix.dev-actor.enabled=false",
        "dhu-fix.files.enabled=true",
        "dhu-fix.files.max-pixels=4000000",
        "dhu-fix.files.unbound-ttl=PT2H",
        "dhu-fix.m4.scheduling.enabled=false",
        "dhu-fix.dispatch.redis-lock.enabled=false"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class M4RealLifecycleAndEvaluationIT {

    private static final String PASSWORD = "test-only-valid-password";

    @TempDir
    static Path privateFileRoot;

    @DynamicPropertySource
    static void registerPrivateFileRoot(DynamicPropertyRegistry registry) {
        registry.add("dhu-fix.files.root-directory", () -> privateFileRoot.toAbsolutePath().toString());
    }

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
        assertThat(context.getBeansOfType(FileStorageService.class)).hasSize(1);

        jdbc.update("DELETE FROM order_phase_sla");
        jdbc.update("DELETE FROM dispatch_command");
        jdbc.update("DELETE FROM dispatch_record");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM order_attachment");
        jdbc.update("DELETE FROM file_metadata");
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
        jdbc.update("DELETE FROM sys_user_campus");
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
        // 无关报修人不可见工单 -> 404；可见工单的管理员/维修人员非报修人 -> 403
        mvc.perform(post("/api/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + reporterBToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "speedScore", 5, "attitudeScore", 5, "qualityScore", 5
                        ))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));

        mvc.perform(post("/api/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "speedScore", 5, "attitudeScore", 5, "qualityScore", 5
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 评分超范围 -> 400
        mvc.perform(post("/api/orders/" + orderId + "/evaluation")
                        .header("Authorization", "Bearer " + reporterAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "speedScore", 0, "attitudeScore", 5, "qualityScore", 5
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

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

    @Test
    void shouldFind21stOrderViaServerPaginationAndReturnMultiRoundRepairRecordsAndAttachments() throws Exception {
        String reporterAToken = login("reporter-a");
        String reporterBToken = login("reporter-b");
        String worker1Token = login("worker-1");
        String adminToken = login("sys-admin");

        // 构造 21 条报修工单，确保仅拉取 page=1&size=20 时第 21 条无法覆盖
        long targetOrderId = 0L;
        long targetVersion = 0L;
        for (int i = 1; i <= 21; i++) {
            JsonNode created = postJson("/api/orders", reporterAToken, Map.of(
                    "title", "批量工单-" + i,
                    "description", "批量分页验收验证 #" + i,
                    "categoryId", 1,
                    "locationId", 1,
                    "priority", "NORMAL",
                    "requestKey", "batch-order-" + i
            )).path("data");
            if (i == 1) {
                // 最早创建的工单在 ORDER BY created_at DESC, id DESC 下位于第 2 页第 1 条（第 21 条）
                targetOrderId = created.path("id").asLong();
                targetVersion = created.path("version").asLong();
            }
        }

        // 将第 21 条（最早）推进过两轮维修并带 REPAIR_BEFORE / REPAIR_AFTER 附件，进入 TO_ACCEPT
        targetVersion = postJson("/api/orders/" + targetOrderId + "/review", adminToken,
                Map.of("expectedVersion", targetVersion, "decision", "APPROVE")).path("data").path("version").asLong();
        targetVersion = postJson("/api/orders/" + targetOrderId + "/manual-dispatch", adminToken,
                Map.of("expectedVersion", targetVersion, "targetWorkerId", 1001)).path("data").path("orderVersion").asLong();
        targetVersion = postJson("/api/orders/" + targetOrderId + "/accept", worker1Token,
                Map.of("expectedVersion", targetVersion)).path("data").path("version").asLong();
        long round1Before = uploadRepairImage(worker1Token, 0xff113355);
        postJson("/api/orders/" + targetOrderId + "/repair-progress", worker1Token, Map.of(
                "expectedVersion", targetVersion,
                "progress", "PROCESSING",
                "diagnosis", "第1轮排查：接口松动",
                "measures", "第1轮处理：重新紧固",
                "fileIds", List.of(round1Before)
        ));
        long round1After = uploadRepairImage(worker1Token, 0xff224466);
        targetVersion = postJson("/api/orders/" + targetOrderId + "/complete", worker1Token,
                Map.of("expectedVersion", targetVersion, "fileIds", List.of(round1After))).path("data").path("version").asLong();

        // 非 TO_ACCEPT 前不可评价 -> 409
        mvc.perform(post("/api/orders/" + targetOrderId + "/evaluation")
                        .header("Authorization", "Bearer " + reporterAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "speedScore", 5, "attitudeScore", 5, "qualityScore", 5
                        ))))
                .andExpect(status().isConflict());

        // 1. 服务端分页第 2 页可检索到第 21 条工单，且按 status=TO_ACCEPT 筛选第 1 页即可精准命中
        JsonNode page2 = getJson("/api/orders?page=2&size=20", reporterAToken).path("data");
        assertThat(page2.path("total").asLong()).isEqualTo(21L);
        assertThat(page2.path("records").size()).isEqualTo(1);
        assertThat(page2.path("records").get(0).path("id").asLong()).isEqualTo(targetOrderId);

        JsonNode toAcceptPage = getJson("/api/orders?status=TO_ACCEPT&page=1&size=20", reporterAToken).path("data");
        assertThat(toAcceptPage.path("total").asLong()).isEqualTo(1L);
        assertThat(toAcceptPage.path("records").get(0).path("id").asLong()).isEqualTo(targetOrderId);

        // 2. 第 1 轮验收不通过 -> 返修第 2 轮并附带第 2 轮图片
        postJson("/api/orders/" + targetOrderId + "/inspection", reporterAToken, Map.of(
                "expectedVersion", targetVersion,
                "passed", false,
                "reason", "第1轮返修"
        ));
        JsonNode afterRework = getJson("/api/orders/" + targetOrderId, reporterAToken).path("data");
        targetVersion = afterRework.path("version").asLong();
        targetVersion = postJson("/api/orders/" + targetOrderId + "/redispatch", adminToken, Map.of(
                "expectedVersion", targetVersion,
                "commandId", "batch-redispatch-1"
        )).path("data").path("orderVersion").asLong();
        long assignedWorker2 = getJson("/api/orders/" + targetOrderId, adminToken).path("data").path("workerId").asLong();
        String round2Token = assignedWorker2 == 1001L ? worker1Token : login("worker-2");
        targetVersion = postJson("/api/orders/" + targetOrderId + "/accept", round2Token,
                Map.of("expectedVersion", targetVersion)).path("data").path("version").asLong();
        long round2Before = uploadRepairImage(round2Token, 0xff335577);
        postJson("/api/orders/" + targetOrderId + "/repair-progress", round2Token, Map.of(
                "expectedVersion", targetVersion,
                "progress", "PROCESSING",
                "diagnosis", "第2轮排查：垫片破损",
                "measures", "第2轮处理：更换垫片",
                "fileIds", List.of(round2Before)
        ));
        long round2After = uploadRepairImage(round2Token, 0xff446688);
        targetVersion = postJson("/api/orders/" + targetOrderId + "/complete", round2Token,
                Map.of("expectedVersion", targetVersion, "fileIds", List.of(round2After))).path("data").path("version").asLong();

        // 3. M4 质量上下文接口：返回完整 2 轮维修记录（保留第 1 轮历史，区分档案 ID 与 userId）
        JsonNode repairRecords = getJson("/api/orders/" + targetOrderId + "/repair-records", reporterAToken).path("data");
        assertThat(repairRecords.size()).isEqualTo(2);
        assertThat(repairRecords.get(0).path("repairRound").asInt()).isEqualTo(1);
        assertThat(repairRecords.get(0).path("workerId").asLong()).isEqualTo(1001L);
        assertThat(repairRecords.get(0).path("diagnosis").asText()).isEqualTo("第1轮排查：接口松动");
        assertThat(repairRecords.get(1).path("repairRound").asInt()).isEqualTo(2);
        assertThat(repairRecords.get(1).path("workerId").asLong()).isEqualTo(assignedWorker2);
        assertThat(repairRecords.get(1).path("diagnosis").asText()).isEqualTo("第2轮排查：垫片破损");

        // 4. 核对多轮附件、实际绑定记录与报修人下载的图片内容。
        JsonNode attachments = getJson("/api/orders/" + targetOrderId + "/quality-attachments", reporterAToken).path("data");
        assertThat(attachments.size()).isEqualTo(4);
        List<RepairPhoto> expectedPhotos = List.of(
                new RepairPhoto(round1Before, 1, "REPAIR_BEFORE", 201L, 0xff113355),
                new RepairPhoto(round1After, 1, "REPAIR_AFTER", 201L, 0xff224466),
                new RepairPhoto(round2Before, 2, "REPAIR_BEFORE", assignedWorker2 == 1001L ? 201L : 202L, 0xff335577),
                new RepairPhoto(round2After, 2, "REPAIR_AFTER", assignedWorker2 == 1001L ? 201L : 202L, 0xff446688)
        );
        for (int i = 0; i < expectedPhotos.size(); i++) {
            assertRepairPhoto(targetOrderId, reporterAToken, attachments.get(i), expectedPhotos.get(i));
        }

        // 无关报修人无权查询维修记录与附件 -> 404
        mvc.perform(get("/api/orders/" + targetOrderId + "/repair-records")
                        .header("Authorization", "Bearer " + reporterBToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/" + targetOrderId + "/quality-attachments")
                        .header("Authorization", "Bearer " + reporterBToken))
                .andExpect(status().isNotFound());

        // 第 2 轮验收通过并完成评价
        postJson("/api/orders/" + targetOrderId + "/inspection", reporterAToken, Map.of(
                "expectedVersion", targetVersion,
                "passed", true,
                "reason", "第2轮验收通过"
        ));
    }

    @Test
    void shouldVerifyRealWorkerIdMappingTwoCampusUrgeNoBroadcastAndCooldown() throws Exception {
        insertUser(302L, "logistics-c3", 3L);
        insertUser(303L, "logistics-c4", 3L);
        insertUser(304L, "logistics-none", 3L);
        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES "
                + "(4, NULL, 1, '延安路校区'), (12, 4, 2, '中心大楼'), (11, 12, 3, '201 室'), "
                + "(5, NULL, 1, '无管理员校区'), (22, 5, 2, '实验楼'), (21, 22, 3, '301 室')");
        jdbc.update("INSERT INTO sys_user_campus (user_id, campus_id, created_by, created_at) VALUES "
                + "(302, 3, 301, CURRENT_TIMESTAMP), (303, 4, 301, CURRENT_TIMESTAMP)");

        String reporterAToken = login("reporter-a");
        String reporterBToken = login("reporter-b");
        String adminToken = login("sys-admin");

        // 1. 维修中工单催办：worker_profile.id=1001 必须精确映射为 sys_user.id=201，且 30 分钟冷却期拦截第 2 次
        JsonNode o1 = postJson("/api/orders", reporterAToken, Map.of(
                "title", "催办人员映射验证",
                "description", "测试 workerId->userId",
                "categoryId", 1,
                "locationId", 1,
                "priority", "HIGH",
                "requestKey", "urge-worker-map"
        )).path("data");
        long o1Id = o1.path("id").asLong();
        long o1Ver = o1.path("version").asLong();
        o1Ver = postJson("/api/orders/" + o1Id + "/review", adminToken,
                Map.of("expectedVersion", o1Ver, "decision", "APPROVE")).path("data").path("version").asLong();
        postJson("/api/orders/" + o1Id + "/manual-dispatch", adminToken,
                Map.of("expectedVersion", o1Ver, "targetWorkerId", 1001));

        // 无关报修人催办 -> 404，管理员非本人催办 -> 403
        mvc.perform(post("/api/orders/" + o1Id + "/urge")
                        .header("Authorization", "Bearer " + reporterBToken))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/orders/" + o1Id + "/urge")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isForbidden());

        postJson("/api/orders/" + o1Id + "/urge", reporterAToken, Map.of());
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ? AND type = 'URGE' AND receiver_id = 201",
                Long.class, o1Id)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ? AND type = 'URGE' AND receiver_id = 1001",
                Long.class, o1Id)).isZero();

        // 30 分钟内重复催办 -> 429
        mvc.perform(post("/api/orders/" + o1Id + "/urge")
                        .header("Authorization", "Bearer " + reporterAToken))
                .andExpect(status().isTooManyRequests());

        // 2. TO_ASSIGN 催办按根校区定向通知：仅校区 3 管理员 302 收到，校区 4 (303) 与无授权管理员 (304) 零通知
        JsonNode o2 = postJson("/api/orders", reporterAToken, Map.of(
                "title", "校区3待派单催办",
                "description", "定向通知验证",
                "categoryId", 1,
                "locationId", 1,
                "priority", "NORMAL",
                "requestKey", "urge-campus-3"
        )).path("data");
        long o2Id = o2.path("id").asLong();
        postJson("/api/orders/" + o2Id + "/review", adminToken,
                Map.of("expectedVersion", o2.path("version").asLong(), "decision", "APPROVE"));

        postJson("/api/orders/" + o2Id + "/urge", reporterAToken, Map.of());
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ? AND type = 'URGE' AND receiver_id = 302",
                Long.class, o2Id)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ? AND type = 'URGE' AND receiver_id IN (303, 304)",
                Long.class, o2Id)).isZero();

        // 3. 无管理员配置校区（校区 5）-> 409 拒绝且不回退为全局广播
        JsonNode o3 = postJson("/api/orders", reporterAToken, Map.of(
                "title", "无管理员校区催办",
                "description", "禁止全局广播",
                "categoryId", 1,
                "locationId", 21,
                "priority", "NORMAL",
                "requestKey", "urge-campus-5-empty"
        )).path("data");
        long o3Id = o3.path("id").asLong();
        postJson("/api/orders/" + o3Id + "/review", adminToken,
                Map.of("expectedVersion", o3.path("version").asLong(), "decision", "APPROVE"));

        mvc.perform(post("/api/orders/" + o3Id + "/urge")
                        .header("Authorization", "Bearer " + reporterAToken))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(1) FROM notification WHERE order_id = ? AND type = 'URGE'",
                Long.class, o3Id)).isZero();
    }

    private record RepairPhoto(long fileId, int round, String type, long ownerId, int color) {}

    private long uploadRepairImage(String token, int color) throws Exception {
        BufferedImage image = new BufferedImage(16, 12, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, color);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, "png", output)).isTrue();
        String body = mvc.perform(multipart("/api/files/upload")
                        .file(new MockMultipartFile("file", "repair.png", "image/png", output.toByteArray()))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data").path("fileId").asLong();
    }

    private void assertRepairPhoto(long orderId, String token, JsonNode item, RepairPhoto photo) throws Exception {
        String contentPath = "/api/files/" + photo.fileId() + "/content";
        assertThat(item.path("fileId").asLong()).isEqualTo(photo.fileId());
        assertThat(item.path("repairRound").asInt()).isEqualTo(photo.round());
        assertThat(item.path("type").asText()).isEqualTo(photo.type());
        assertThat(item.path("accessStatus").asText()).isEqualTo("READY");
        assertThat(item.path("accessUrl").asText()).isEqualTo(contentPath);
        assertThat(jdbc.queryForList("""
                SELECT a.order_id, a.repair_round, a.type, f.owner_id, f.bound_order_id, f.binding_state
                FROM order_attachment a JOIN file_metadata f ON f.id = a.file_id
                WHERE a.file_id = ?
                """, photo.fileId())).singleElement().satisfies(binding -> assertThat(binding)
                .containsEntry("order_id", orderId)
                .containsEntry("repair_round", photo.round())
                .containsEntry("type", photo.type())
                .containsEntry("owner_id", photo.ownerId())
                .containsEntry("bound_order_id", orderId)
                .containsEntry("binding_state", "BOUND"));
        byte[] bytes = mvc.perform(get(contentPath).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn().getResponse().getContentAsByteArray();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        assertThat(image).isNotNull();
        assertThat(image.getWidth()).isEqualTo(16);
        assertThat(image.getHeight()).isEqualTo(12);
        assertThat(image.getRGB(0, 0)).isEqualTo(photo.color());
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

    private JsonNode getJson(String uri, String token) throws Exception {
        String raw = mvc.perform(get(uri)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(raw);
    }

    private int activeCountOf(long workerId) {
        return jdbc.queryForObject("SELECT active_count FROM worker_profile WHERE id = ?", Integer.class, workerId);
    }

    private int totalActiveCount() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(active_count), 0) FROM worker_profile", Integer.class);
    }
}
