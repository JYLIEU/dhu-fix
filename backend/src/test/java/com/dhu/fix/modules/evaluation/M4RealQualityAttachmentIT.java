package com.dhu.fix.modules.evaluation;

import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.stub.InMemoryWorkOrderStub;
import com.dhu.fix.modules.stub.TestIdentityStub;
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
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * R4-M4-02：真实文件开启集成测试（无 Stub）。
 * 覆盖文件上传 -> M2 建单绑定(REPORT) -> M3 两轮维修绑定(REPAIR_BEFORE/REPAIR_AFTER) ->
 * M4 质量附件授权清单(READY + /api/files/{id}/content) -> M1 私有文件内容流读取、
 * 以及 M4 质量 4 个 GET 接口的校区 Fail-Closed 隔离矩阵与缺失/未绑定文件降级。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:m4_real_attachment_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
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
class M4RealQualityAttachmentIT {

    private static final String PASSWORD = "Real-Attachment-Test-Password";
    private static final List<String> QUALITY_ENDPOINTS =
            List.of("/acceptances", "/quality-attachments", "/repair-records", "/evaluation");

    @TempDir
    static Path tempFileRoot;

    @DynamicPropertySource
    static void registerFileRoot(DynamicPropertyRegistry registry) {
        registry.add("dhu-fix.files.root-directory", () -> tempFileRoot.toAbsolutePath().toString());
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

    @BeforeEach
    void setUp() {
        assertThat(context.getBeansOfType(InMemoryWorkOrderStub.class)).isEmpty();
        assertThat(context.getBeansOfType(TestIdentityStub.class)).isEmpty();
        assertThat(context.getBeansOfType(FileStorageService.class)).isNotEmpty();

        jdbc.update("DELETE FROM file_metadata");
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
                + "(1, ?, '报修用户'), (2, ?, '维修人员'), (3, ?, '后勤管理员'), (4, ?, '系统管理员')",
                RoleCodes.REPORTER, RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN, RoleCodes.SYS_ADMIN);

        insertUser(101L, "att-reporter-a", 1L);
        insertUser(102L, "att-reporter-b", 1L);
        insertUser(201L, "att-worker-1", 2L);
        insertUser(202L, "att-worker-unassigned", 2L);
        insertUser(301L, "att-sys-admin", 4L);
        insertUser(302L, "att-logistics-c3", 3L);
        insertUser(303L, "att-logistics-c4", 3L);
        insertUser(304L, "att-logistics-none", 3L);

        // 仅 1001 具备校区 3 的技能与服务区域，确保两轮维修均派给 1001，1002 始终未派工
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, category_id, location_id, capacity, active_count, proficiency) "
                + "VALUES (1001, 201, TRUE, 1, 1, 5, 0, 90), (1002, 202, TRUE, 1, 11, 5, 0, 85)");
        jdbc.update("INSERT INTO worker_skill (worker_id, category_id, proficiency) VALUES (1001, 1, 90), (1002, 1, 85)");
        jdbc.update("INSERT INTO worker_area (worker_id, location_id) VALUES (1001, 1), (1002, 11)");

        jdbc.update("INSERT INTO campus_location (id, parent_id, level, name) VALUES "
                + "(3, NULL, 1, '松江校区'), (2, 3, 2, '第一教学楼'), (1, 2, 3, '101 教室'), "
                + "(4, NULL, 1, '延安路校区'), (12, 4, 2, '中心大楼'), (11, 12, 3, '201 室')");
        jdbc.update("INSERT INTO sys_user_campus (user_id, campus_id, created_by, created_at) VALUES "
                + "(302, 3, 301, CURRENT_TIMESTAMP), (303, 4, 301, CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO fault_category (id, name) VALUES (1, '水电')");
        jdbc.update("INSERT INTO dispatch_config (strategy) VALUES ('WEIGHTED')");
    }

    @Test
    void shouldRunRealMultiRoundAttachmentLifecycleAndEnforceQualityAccessIsolation() throws Exception {
        String reporterAToken = login("att-reporter-a");
        String reporterBToken = login("att-reporter-b");
        String worker1Token = login("att-worker-1");
        String workerUnassignedToken = login("att-worker-unassigned");
        String sysAdminToken = login("att-sys-admin");
        String logisticsC3Token = login("att-logistics-c3");
        String logisticsC4Token = login("att-logistics-c4");
        String logisticsNoneToken = login("att-logistics-none");

        // 1. 报修人 A 上传真实 PNG 报修图并建单绑定 (REPORT)
        long reportFileId = uploadImage(reporterAToken, "report.png", "image/png", validImage("png", 24, 16));
        long unboundFileId = uploadImage(reporterAToken, "unbound.png", "image/png", validImage("png", 16, 16));

        JsonNode created = postJson("/api/orders", reporterAToken, Map.of(
                "title", "真实附件工单",
                "description", "一教101灯管闪烁",
                "categoryId", 1,
                "locationId", 1,
                "priority", "HIGH",
                "requestKey", "real-att-order-1",
                "fileIds", List.of(reportFileId)
        )).path("data");
        long orderId = created.path("id").asLong();
        long ver = created.path("version").asLong();

        ver = postJson("/api/orders/" + orderId + "/review", sysAdminToken,
                Map.of("expectedVersion", ver, "decision", "APPROVE")).path("data").path("version").asLong();
        ver = postJson("/api/orders/" + orderId + "/manual-dispatch", sysAdminToken,
                Map.of("expectedVersion", ver, "targetWorkerId", 1001)).path("data").path("orderVersion").asLong();

        // 2. 第 1 轮维修：worker1 接单 -> 上传维修前 JPEG -> 提交进度 -> 上传维修后 PNG -> 完工
        ver = postJson("/api/orders/" + orderId + "/accept", worker1Token,
                Map.of("expectedVersion", ver)).path("data").path("version").asLong();
        String repairRecordsUri = "/api/orders/" + orderId + "/repair-records";
        JsonNode inProgress = getJson(repairRecordsUri, reporterAToken).path("data").get(0);
        assertThat(inProgress.path("progress").asText()).isEqualTo("INSPECTING");
        assertThat(inProgress.path("finishedAt").isNull()).isTrue();
        assertThat(inProgress.path("workerName").asText()).isEqualTo("att-worker-1-display");
        long r1BeforeId = uploadImage(worker1Token, "r1-before.jpg", "image/jpeg", validImage("jpeg", 32, 24));
        postJson("/api/orders/" + orderId + "/repair-progress", worker1Token, Map.of(
                "expectedVersion", ver,
                "progress", "PROCESSING",
                "diagnosis", "镇流器老化",
                "measures", "更换镇流器",
                "fileIds", List.of(r1BeforeId)
        ));
        long r1AfterId = uploadImage(worker1Token, "r1-after.png", "image/png", validImage("png", 32, 24));
        ver = postJson("/api/orders/" + orderId + "/complete", worker1Token,
                Map.of("expectedVersion", ver, "fileIds", List.of(r1AfterId))).path("data").path("version").asLong();

        // 3. 第 1 轮验收不通过 -> REWORK -> 第 2 轮维修与附件绑定 -> 第 2 轮验收通过 -> 评价
        postJson("/api/orders/" + orderId + "/inspection", reporterAToken, Map.of(
                "expectedVersion", ver,
                "passed", false,
                "reason", "第1轮仍有闪烁"
        ));
        ver = getJson("/api/orders/" + orderId, reporterAToken).path("data").path("version").asLong();
        ver = postJson("/api/orders/" + orderId + "/redispatch", sysAdminToken, Map.of(
                "expectedVersion", ver,
                "commandId", "real-att-redispatch-1"
        )).path("data").path("orderVersion").asLong();
        ver = postJson("/api/orders/" + orderId + "/accept", worker1Token,
                Map.of("expectedVersion", ver)).path("data").path("version").asLong();
        long r2BeforeId = uploadImage(worker1Token, "r2-before.jpg", "image/jpeg", validImage("jpeg", 40, 30));
        postJson("/api/orders/" + orderId + "/repair-progress", worker1Token, Map.of(
                "expectedVersion", ver,
                "progress", "PROCESSING",
                "diagnosis", "灯脚接触不良",
                "measures", "更换灯座并测试",
                "fileIds", List.of(r2BeforeId)
        ));
        long r2AfterId = uploadImage(worker1Token, "r2-after.png", "image/png", validImage("png", 40, 30));
        ver = postJson("/api/orders/" + orderId + "/complete", worker1Token,
                Map.of("expectedVersion", ver, "fileIds", List.of(r2AfterId))).path("data").path("version").asLong();

        postJson("/api/orders/" + orderId + "/inspection", reporterAToken, Map.of(
                "expectedVersion", ver,
                "passed", true,
                "reason", "亮度稳定，验收通过"
        ));
        postJson("/api/orders/" + orderId + "/evaluation", reporterAToken, Map.of(
                "speedScore", 5,
                "attitudeScore", 5,
                "qualityScore", 5,
                "content", "返修响应及时"
        ));

        // 4. 校验 /quality-attachments 返回多轮全部 5 个 READY 附件及真实 /api/files/{id}/content
        JsonNode attList = getJson("/api/orders/" + orderId + "/quality-attachments", reporterAToken).path("data");
        assertThat(attList.size()).isEqualTo(5);
        List<Long> expectedFileIds = List.of(reportFileId, r1BeforeId, r1AfterId, r2BeforeId, r2AfterId);
        List<Long> actualFileIds = new ArrayList<>();
        for (JsonNode item : attList) {
            long fid = item.path("fileId").asLong();
            actualFileIds.add(fid);
            assertThat(item.path("accessStatus").asText()).isEqualTo("READY");
            assertThat(item.path("accessUrl").asText()).isEqualTo("/api/files/" + fid + "/content");
        }
        assertThat(actualFileIds).containsExactlyInAnyOrderElementsOf(expectedFileIds);
        assertThat(attList).anySatisfy(item -> {
            assertThat(item.path("fileId").asLong()).isEqualTo(reportFileId);
            assertThat(item.path("repairRound").asInt()).isEqualTo(1);
            assertThat(item.path("type").asText()).isEqualTo("REPORT");
        });
        assertThat(attList).anySatisfy(item -> {
            assertThat(item.path("fileId").asLong()).isEqualTo(r2BeforeId);
            assertThat(item.path("repairRound").asInt()).isEqualTo(2);
            assertThat(item.path("type").asText()).isEqualTo("REPAIR_BEFORE");
        });
        assertThat(attList).anySatisfy(item -> {
            assertThat(item.path("fileId").asLong()).isEqualTo(r2AfterId);
            assertThat(item.path("repairRound").asInt()).isEqualTo(2);
            assertThat(item.path("type").asText()).isEqualTo("REPAIR_AFTER");
        });

        // 5. 合法角色矩阵：本人报修人 / 派工维修工 / SYS_ADMIN / 同校区 LOGISTICS_ADMIN 均可通过 M4 四接口与文件内容接口
        for (String allowedToken : List.of(reporterAToken, worker1Token, sysAdminToken, logisticsC3Token)) {
            assertAllQualityEndpointsOk(orderId, allowedToken);
            for (long fid : expectedFileIds) {
                MvcResult contentRes = mvc.perform(get("/api/files/" + fid + "/content")
                                .header("Authorization", "Bearer " + allowedToken))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                        .andReturn();
                byte[] bytes = contentRes.getResponse().getContentAsByteArray();
                assertThat(ImageIO.read(new ByteArrayInputStream(bytes))).isNotNull();
            }
        }

        // 6. M2 工单可见性将不可见工单与找不到工单统一为 HTTP 404。
        // M1 内容接口对已绑定但未授权的文件保留 403，缺失或未绑定文件返回 404。
        long missingId = 999999L;
        for (String deniedToken : List.of(reporterBToken, workerUnassignedToken, logisticsNoneToken, logisticsC4Token)) {
            assertAllQualityEndpointsRejected(orderId, deniedToken, 404);
            assertAllQualityEndpointsRejected(missingId, deniedToken, 404);
            for (long fid : expectedFileIds) {
                mvc.perform(get("/api/files/" + fid + "/content")
                                .header("Authorization", "Bearer " + deniedToken))
                        .andExpect(status().isForbidden());
            }
            mvc.perform(get("/api/files/" + missingId + "/content")
                            .header("Authorization", "Bearer " + deniedToken))
                    .andExpect(status().isNotFound());
        }
        assertAllQualityEndpointsRejected(missingId, sysAdminToken, 404);
        assertAllQualityEndpointsRejected(orderId, null, 401);
        mvc.perform(get("/api/files/" + reportFileId + "/content"))
                .andExpect(status().isUnauthorized());

        // 7. 角色禁止及显式选择无权校区的请求保留 403。
        mvc.perform(get("/api/statistics/overview").header("Authorization", "Bearer " + reporterAToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/statistics/overview").param("campusId", "4")
                        .header("Authorization", "Bearer " + logisticsC3Token))
                .andExpect(status().isForbidden());

        // 8. 未绑定文件与不存在文件返回 404；缺失文件元数据导致工单附件降级为 BLOCKED_404
        mvc.perform(get("/api/files/" + unboundFileId + "/content")
                        .header("Authorization", "Bearer " + reporterAToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/files/" + missingId + "/content")
                        .header("Authorization", "Bearer " + reporterAToken))
                .andExpect(status().isNotFound());

        jdbc.update("INSERT INTO order_attachment (order_id, file_id, repair_round, type) VALUES (?, 888888, 2, 'RESULT')", orderId);
        JsonNode withBroken = getJson("/api/orders/" + orderId + "/quality-attachments", reporterAToken).path("data");
        assertThat(withBroken.size()).isEqualTo(6);
        assertThat(withBroken).anySatisfy(item -> {
            assertThat(item.path("fileId").asLong()).isEqualTo(888888L);
            assertThat(item.path("accessStatus").asText()).isEqualTo("BLOCKED_404");
            assertThat(item.path("accessUrl").isNull()).isTrue();
        });

        // 历史完工数据可能保留旧子状态，且当前账号可能已停用。
        JsonNode outcomes = getJson("/api/orders/" + orderId + "/acceptances", reporterAToken).path("data");
        assertThat(outcomes).hasSize(2);
        assertThat(outcomes.get(0).path("repairRound").asInt()).isEqualTo(1);
        assertThat(outcomes.get(0).path("passed").asBoolean()).isFalse();
        assertThat(outcomes.get(0).path("reason").asText()).isEqualTo("第1轮仍有闪烁");
        assertThat(outcomes.get(1).path("repairRound").asInt()).isEqualTo(2);
        assertThat(outcomes.get(1).path("passed").asBoolean()).isTrue();

        jdbc.update("UPDATE repair_record SET progress = 'PROCESSING' WHERE order_id = ? AND repair_round = 1", orderId);
        jdbc.update("UPDATE sys_user SET status = 'DISABLED' WHERE id = 201");
        JsonNode completed = getJson(repairRecordsUri, reporterAToken).path("data");
        assertThat(completed).hasSize(2).allSatisfy(record -> {
            assertThat(record.path("progress").asText()).isEqualTo("COMPLETED");
            assertThat(record.path("finishedAt").isTextual()).isTrue();
            assertThat(record.path("workerName").asText()).isEqualTo("att-worker-1-display");
            assertThat(record.has("username")).isFalse();
            assertThat(record.has("userId")).isFalse();
        });

        jdbc.update("UPDATE repair_record SET worker_id = 888888 WHERE order_id = ? AND repair_round = 1", orderId);
        JsonNode missingProfile = getJson(repairRecordsUri, reporterAToken).path("data").get(0);
        assertThat(missingProfile.path("repairRound").asInt()).isEqualTo(1);
        assertThat(missingProfile.path("workerName").isNull()).isTrue();
    }

    private void assertAllQualityEndpointsOk(long orderId, String token) throws Exception {
        for (String suffix : QUALITY_ENDPOINTS) {
            mvc.perform(get("/api/orders/" + orderId + suffix)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200));
        }
    }

    private void assertAllQualityEndpointsRejected(long orderId, String token, int expectedStatus) throws Exception {
        for (String suffix : QUALITY_ENDPOINTS) {
            var request = get("/api/orders/" + orderId + suffix);
            if (token != null) {
                request.header("Authorization", "Bearer " + token);
            }
            mvc.perform(request)
                    .andExpect(status().is(expectedStatus))
                    .andExpect(jsonPath("$.code").value(expectedStatus));
        }
    }

    private long uploadImage(String token, String filename, String contentType, byte[] bytes) throws Exception {
        MockMultipartFile part = new MockMultipartFile("file", filename, contentType, bytes);
        String raw = mvc.perform(multipart("/api/files/upload")
                        .file(part)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(raw).path("data").path("fileId").asLong();
    }

    private static byte[] validImage(String format, int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(width, height,
                "png".equals(format) ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                img.setRGB(x, y, 0xff2266aa);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(img, format, out)).isTrue();
        return out.toByteArray();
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
}
