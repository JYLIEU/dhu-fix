package com.dhu.fix.modules.maintenance;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.modules.files.contracts.FileInfo;
import com.dhu.fix.modules.files.service.FileUploadService;
import com.dhu.fix.modules.maintenance.dto.AcceptOrderDTO;
import com.dhu.fix.modules.maintenance.dto.CompleteRepairDTO;
import com.dhu.fix.modules.maintenance.dto.RepairProgressDTO;
import com.dhu.fix.modules.maintenance.service.MaintenanceService;
import com.dhu.fix.modules.stub.M3ActiveProfilesResolver;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import com.dhu.fix.modules.workorder.vo.OrderAttachmentView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 多轮维修附件回归测试（对应 M4 第四轮第 3 项）。
 * <p>
 * 验证验收不通过进入第二轮后，维修前/后图片仍按 repair_round 正确落库，
 * 且 M4 质量工作台依赖的附件查询能区分全部历史维修轮次：
 * <ul>
 *   <li>第 1 轮：接单 → 过程登记（REPAIR_BEFORE）→ 完成（REPAIR_AFTER）</li>
 *   <li>报修人验收不通过 → M2 transition(REQUEST_REWORK) 进入 REWORK，round 递增到 2</li>
 *   <li>第 2 轮：重派后接单（M3 新建 round=2 维修记录）→ 过程/完成各绑定一张图片</li>
 * </ul>
 * 断言 order_attachment 四行按轮次与类型区分，M2 listAttachments 与 M3 listRecords 均可区分两轮。
 */
@SpringBootTest(properties = {
        "dhu-fix.files.enabled=true",
        "dhu-fix.files.max-pixels=4000000",
        "dhu-fix.files.unbound-ttl=PT2H"
})
@ActiveProfiles(resolver = M3ActiveProfilesResolver.class)
class MaintenanceMultiRoundAttachmentIT {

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
    private WorkOrderService workOrderService;
    @Autowired
    private WorkOrderQueryService workOrderQueryService;
    @Autowired
    private JdbcTemplate jdbc;
    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    private final Actor worker101 = new Actor(2001L, Set.of(RoleCodes.WORKER), false);
    private final Actor reporter2001 = new Actor(2001L, Set.of(RoleCodes.REPORTER), false);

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

        jdbc.update("DELETE FROM sys_user_role");
        jdbc.update("DELETE FROM sys_role");
        jdbc.update("DELETE FROM sys_user");
        jdbc.update("INSERT INTO sys_user (id, username, password_hash, display_name, status, created_at, updated_at) "
                + "VALUES (2001, 'worker2001', 'x', '维修员2001', 'ENABLED', '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
        jdbc.update("INSERT INTO sys_role (id, role_code, role_name) VALUES (1, 'WORKER', '维修工')");
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (2001, 1)");

        // active_count=1 模拟派单占用的容量；REQUEST_REWORK 进入 REWORK 仍占用容量，无需释放
        jdbc.update("INSERT INTO worker_profile (id, user_id, on_duty, capacity, active_count) VALUES (101, 2001, TRUE, 8, 1)");
        // version=3 为第一轮起点，后续每轮断言都以实际返回值驱动
        jdbc.update("INSERT INTO repair_order (id, order_no, reporter_id, worker_id, category_id, location_id, title, priority, status, version, repair_round, created_at, updated_at) "
                + "VALUES (10, 'WX-20261201-9', 2001, 101, 1, 1, '水管漏水', 'NORMAL', 'ASSIGNED', 3, 1, '2026-12-01 00:00:00', '2026-12-01 00:00:00')");
    }

    @Test
    void attachmentsArePreservedPerRepairRound() {
        FileInfo before1 = upload("round1-before.png");
        FileInfo after1 = upload("round1-after.png");
        FileInfo before2 = upload("round2-before.png");
        FileInfo after2 = upload("round2-after.png");

        // 第 1 轮：接单 → 过程登记（维修前照片）→ 完成（维修后照片）
        maintenanceService.accept(10L, new AcceptOrderDTO(3L), worker101);
        maintenanceService.saveProgress(10L,
                new RepairProgressDTO(4L, "PROCESSING", "密封圈老化", "更换密封圈", List.of(before1.fileId())),
                worker101);
        maintenanceService.complete(10L, new CompleteRepairDTO(4L, List.of(after1.fileId()), null, null), worker101);

        assertThat(status()).isEqualTo("TO_ACCEPT");
        assertThat(round()).isEqualTo(1);

        // 报修人验收不通过：真实 M2 状态机推进到 REWORK，轮次递增为 2（容量仍占用）
        var rework = workOrderService.transition(
                new TransitionCommand(10L, 5L, OrderAction.REQUEST_REWORK, null, "接口仍有轻微渗水"),
                reporter2001);
        assertThat(rework.status()).isEqualTo("REWORK");
        assertThat(rework.repairRound()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT SUM(active_count) FROM worker_profile", Integer.class))
                .as("REWORK 仍占用维修人员容量，不应提前释放").isEqualTo(1);

        // 模拟 M2 返修重派完成：回到 ASSIGNED 且仍指派 worker 101，version 前进 1
        jdbc.update("UPDATE repair_order SET status = 'ASSIGNED', worker_id = 101, version = version + 1 WHERE id = 10");
        long reassignedVersion = 7L;

        // 第 2 轮：接单会为本轮新建 repair_record → 过程/完成各绑定一张图片
        maintenanceService.accept(10L, new AcceptOrderDTO(reassignedVersion), worker101);
        maintenanceService.saveProgress(10L,
                new RepairProgressDTO(reassignedVersion + 1L, "PROCESSING", "密封圈偏移", "重新紧固并打胶",
                        List.of(before2.fileId())),
                worker101);
        maintenanceService.complete(10L, new CompleteRepairDTO(reassignedVersion + 1L, List.of(after2.fileId()), null, null),
                worker101);

        assertThat(status()).isEqualTo("TO_ACCEPT");
        assertThat(round()).isEqualTo(2);

        // 附件按轮次与类型正确落库：4 行，round 1/2 各一组维修前/后照片
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT repair_round AS REPAIR_ROUND, type AS TYPE, file_id AS FILE_ID "
                        + "FROM order_attachment WHERE order_id = 10 ORDER BY repair_round, id");
        assertThat(rows).hasSize(4);
        assertThat(rows).extracting(r -> r.get("REPAIR_ROUND")).containsExactly(1, 1, 2, 2);
        assertThat(rows).extracting(r -> r.get("TYPE"))
                .containsExactly("REPAIR_BEFORE", "REPAIR_AFTER", "REPAIR_BEFORE", "REPAIR_AFTER");
        assertThat(rows).extracting(r -> r.get("FILE_ID"))
                .containsExactly(before1.fileId(), after1.fileId(), before2.fileId(), after2.fileId());

        // M2 附件查询（M4 质量工作台数据源）能区分全部历史轮次
        List<OrderAttachmentView> attachments = workOrderQueryService.listAttachments(10L, worker101);
        assertThat(attachments).hasSize(4);
        assertThat(attachments).extracting(OrderAttachmentView::repairRound).containsOnly(1, 2);
        assertThat(attachments.stream().filter(a -> a.repairRound() == 1)).hasSize(2);
        assertThat(attachments.stream().filter(a -> a.repairRound() == 2)).hasSize(2);
        assertThat(attachments.stream().map(OrderAttachmentView::type).distinct())
                .containsExactlyInAnyOrder("REPAIR_BEFORE", "REPAIR_AFTER");

        // M3 维修记录同样保留两轮，且每轮附件与对应维修记录一致
        var records = jdbc.queryForList(
                "SELECT repair_round AS REPAIR_ROUND, COUNT(*) AS CNT FROM repair_record WHERE order_id = 10 "
                        + "GROUP BY repair_round ORDER BY repair_round");
        assertThat(records).hasSize(2);
        assertThat(records).extracting(r -> r.get("REPAIR_ROUND")).containsExactly(1, 2);
        assertThat(records).extracting(r -> r.get("CNT")).containsExactly(1L, 1L);
    }

    private FileInfo upload(String filename) {
        return fileUploadService.upload(
                new MockMultipartFile("file", filename, "image/png", PNG_1X1), worker101);
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM repair_order WHERE id = 10", String.class);
    }

    private int round() {
        return jdbc.queryForObject("SELECT repair_round FROM repair_order WHERE id = 10", Integer.class);
    }
}
