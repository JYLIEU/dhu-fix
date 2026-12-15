package com.dhu.fix.modules.maintenance;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.files.contracts.FileInfo;
import com.dhu.fix.modules.files.service.FileUploadService;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.dto.CompleteRepairDTO;
import com.dhu.fix.modules.maintenance.dto.RepairProgressDTO;
import com.dhu.fix.modules.maintenance.service.MaintenanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import com.dhu.fix.modules.stub.M3ActiveProfilesResolver;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 维修照片链路端到端集成测试：开启 M1 文件模块（本地磁盘存储），
 * 与真实的 M2 附件绑定服务联跑（不 mock）。
 * <p>
 * 链路：维修员上传图片（M1 FileUploadService 写对象 + 元数据）→
 * M3 过程登记 / 完成提交携带 fileId → M2 attach 写 order_attachment。
 * <p>
 * 本类同时锁定附件类型口径：M2 白名单为 REPORT / REPAIR_BEFORE / REPAIR_AFTER / RESULT，
 * M3 过程登记用 REPAIR_BEFORE、完成提交用 REPAIR_AFTER。
 */
@SpringBootTest(properties = {
        "dhu-fix.files.enabled=true",
        "dhu-fix.files.max-pixels=4000000",
        "dhu-fix.files.unbound-ttl=PT2H"
})
@ActiveProfiles(resolver = M3ActiveProfilesResolver.class)
class MaintenanceAttachmentIT {

    /** 1x1 标准 PNG（含合法 CRC 与 IEND），通过 M1 图片校验。 */
    private static final byte[] PNG_1X1 = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    @TempDir
    static Path storageRoot;

    @Autowired
    private FileUploadService fileUploadService;
    @Autowired
    private MaintenanceService maintenanceService;
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    private final Actor worker101 = new Actor(2001L, Set.of(RoleCodes.WORKER), false);

    /**
     * M1 的 DispatchWorkerDirectoryAdapter 通过 sys_user/sys_role 校验账号。
     * H2 测试 schema 里没有这些表，由本方法按方言补齐；MySQL 上迁移脚本已建好，直接跳过。
     */
    private void prepareAuthSchema() {
        if (!datasourceUrl.startsWith("jdbc:h2")) {
            return;
        }
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user ("
                + "id BIGINT PRIMARY KEY, username VARCHAR(64) NOT NULL UNIQUE, password_hash VARCHAR(100), "
                + "display_name VARCHAR(100), status VARCHAR(16), created_at TIMESTAMP(3), updated_at TIMESTAMP(3))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_role ("
                + "id BIGINT PRIMARY KEY, role_code VARCHAR(32) NOT NULL UNIQUE, role_name VARCHAR(64))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS sys_user_role ("
                + "user_id BIGINT NOT NULL, role_id BIGINT NOT NULL, UNIQUE (user_id, role_id))");
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS base_location_id BIGINT");
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS created_at TIMESTAMP(3)");
        jdbc.execute("ALTER TABLE worker_profile ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP(3)");
    }

    @DynamicPropertySource
    static void registerStorageRoot(DynamicPropertyRegistry registry) {
        registry.add("dhu-fix.files.root-directory", () -> storageRoot.toAbsolutePath().toString());
    }

    @BeforeEach
    void setUp() {
        prepareAuthSchema();
        // 按外键依赖顺序清理：MySQL 的迁移脚本带真实外键，顺序错误会触发 RESTRICT
        jdbc.update("DELETE FROM order_attachment");
        jdbc.update("DELETE FROM stock_record");
        jdbc.update("DELETE FROM material_request_detail");
        jdbc.update("DELETE FROM material_request");
        jdbc.update("DELETE FROM repair_record");
        jdbc.update("DELETE FROM order_flow");
        jdbc.update("DELETE FROM repair_order");
        jdbc.update("DELETE FROM worker_profile");
        jdbc.update("DELETE FROM material");
        jdbc.update("DELETE FROM material_category");
        jdbc.update("DELETE FROM file_metadata");

        // M1 的 DispatchWorkerDirectoryAdapter 通过 sys_user/sys_role 校验账号，需提供种子数据
        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (2001, 'worker2001', 'x', '维修员2001', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES (1, 'WORKER', '维修工')");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (2001, 1)");

        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, capacity) VALUES (101, 2001, TRUE, 8)");
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, title, priority, status, version, repair_round, created_at, updated_at) "
                + "VALUES (10, 'WX-20261201-2', 2001, 101, 1, 1, '灯具不亮', 'NORMAL', 'ASSIGNED', 3, 1, '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
    }

    @Test
    void progressAndCompleteBindPhotosToCurrentRound() {
        FileInfo before = fileUploadService.upload(
                new MockMultipartFile("file", "before.png", "image/png", PNG_1X1), worker101);
        FileInfo after = fileUploadService.upload(
                new MockMultipartFile("file", "after.png", "image/png", PNG_1X1), worker101);

        maintenanceService.accept(10L, new AcceptOrderDTO(3L), worker101);
        maintenanceService.saveProgress(10L,
                new RepairProgressDTO(4L, "INSPECTING", "镇流器损坏", "更换镇流器", List.of(before.fileId())),
                worker101);
        maintenanceService.complete(10L, new CompleteRepairDTO(4L, List.of(after.fileId()), null, null), worker101);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT order_id AS ORDER_ID, file_id AS FILE_ID, repair_round AS REPAIR_ROUND, type AS TYPE FROM order_attachment WHERE order_id = 10 ORDER BY id");
        assertThat(rows).hasSize(2);
        Map<String, Object> progressRow = rows.get(0);
        assertThat(progressRow.get("ORDER_ID")).isEqualTo(10L);
        assertThat(progressRow.get("FILE_ID")).isEqualTo(before.fileId());
        assertThat(progressRow.get("REPAIR_ROUND")).isEqualTo(1);
        assertThat(progressRow.get("TYPE")).isEqualTo("REPAIR_BEFORE");
        Map<String, Object> completeRow = rows.get(1);
        assertThat(completeRow.get("FILE_ID")).isEqualTo(after.fileId());
        assertThat(completeRow.get("TYPE")).isEqualTo("REPAIR_AFTER");

        // 附件绑定不应阻断完成，工单照常进入待验收
        assertThat(jdbc.queryForObject("SELECT status FROM repair_order WHERE id = 10", String.class))
                .isEqualTo("TO_ACCEPT");
        // 两份文件元数据均已落库且来自本次上传
        Long metadataCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM file_metadata WHERE owner_id = 2001", Long.class);
        assertThat(metadataCount).isEqualTo(2L);
    }
}
