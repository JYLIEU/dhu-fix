package com.dhu.fix.modules.files;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.security.JwtTokenService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import java.nio.file.Path;

import static com.dhu.fix.modules.files.FileStorageServiceTest.OWNER;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:m1_fileaudit;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.sql.init.schema-locations=classpath:schema-m1-auth-h2.sql,classpath:schema-files-h2.sql",
        "dhu-fix.files.enabled=true", "dhu-fix.files.cleanup-enabled=false",
        "dhu-fix.files.max-pixels=4000000", "dhu-fix.files.unbound-ttl=PT2H", "dhu-fix.dev-actor.enabled=false"})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class FileOperationLogIntegrationTest {
    @TempDir static Path root;
    @DynamicPropertySource static void storage(DynamicPropertyRegistry registry) {
        registry.add("dhu-fix.files.root-directory", () -> root.toString());
    }
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired JwtTokenService jwt;
    @Autowired FileStorageService files;

    @BeforeEach void clear() { db.update("DELETE FROM operation_log"); }

    @Test void bothUploadPathsRecordOneSafeEventEach() throws Exception {
        db.update("INSERT INTO sys_user VALUES(2001,'file-test','unused','Test','ENABLED',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
        db.update("INSERT INTO sys_role VALUES(1,'REPORTER','Reporter')");
        db.update("INSERT INTO sys_user_role VALUES(2001,1)");
        String token = jwt.issue(2001,0);
        var file = ImageValidationServiceTest.png();
        mvc.perform(multipart("/api/files/upload").file(file).header("Authorization","Bearer " + token))
                .andExpect(status().isOk());
        files.upload(file,OWNER);
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM operation_log",Integer.class));
        assertEquals(2, db.queryForObject("""
                SELECT COUNT(DISTINCT f.id) FROM file_metadata f JOIN operation_log a ON a.target_id=CAST(f.id AS VARCHAR)
                WHERE a.actor_user_id=2001 AND a.action='FILE_UPLOAD' AND a.outcome='SUCCESS'
                """,Integer.class));
        String rows = db.queryForList("SELECT * FROM operation_log").toString();
        assertFalse(rows.contains(token) || rows.contains(file.getOriginalFilename()) ||
                rows.contains(root.toString()) || rows.contains("uploads/"));
        for (String key : db.queryForList("SELECT object_key FROM file_metadata",String.class)) {
            assertFalse(rows.contains(key));
        }
    }

    @Test void rejectedUploadIsFailedNotRolledBack() {
        var file = new MockMultipartFile("file","sensitive-name.png","image/png","private-bytes".getBytes());
        assertThrows(BusinessException.class, () -> files.upload(file,OWNER));
        var row = db.queryForMap("SELECT * FROM operation_log");
        assertEquals("FAILED",row.get("outcome"));
        assertEquals("FILE_UPLOAD",row.get("action"));
        assertNull(row.get("target_id"));
        assertFalse(row.toString().contains("sensitive-name") || row.toString().contains("private-bytes"));
    }
}
