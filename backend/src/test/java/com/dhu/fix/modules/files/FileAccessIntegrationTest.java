package com.dhu.fix.modules.files;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.CurrentActorProvider;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.exception.GlobalExceptionHandler;
import com.dhu.fix.modules.dispatch.spi.WorkerDirectoryPort;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.files.controller.FileContentController;
import com.dhu.fix.modules.files.mapper.FileMetadataMapper;
import com.dhu.fix.modules.files.storage.ReadableObjectStorageClient;
import com.dhu.fix.modules.workorder.contracts.AttachmentAccessService;
import com.dhu.fix.modules.workorder.mapper.OrderAttachmentMapper;
import com.dhu.fix.modules.workorder.mapper.RepairOrderMapper;
import com.dhu.fix.modules.workorder.service.impl.AttachmentAccessServiceImpl;
import com.dhu.fix.modules.workorder.spi.AdminCampusScopePort;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

import static com.dhu.fix.modules.files.FileStorageServiceTest.OWNER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FileAccessIntegrationTest {
    @TempDir Path root;
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private FileStorageService files;
    private JdbcTemplate jdbc;
    private MockMvc mvc;
    private long id;
    private Actor actor = new Actor(42L, Set.of("REPORTER"), false);

    @BeforeEach void start() throws Exception {
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "dhu-fix.files.enabled=true", "dhu-fix.files.max-pixels=4000000",
                "dhu-fix.files.unbound-ttl=PT2H", "dhu-fix.files.root-directory=" + root.toString().replace('\\','/'));
        context.register(FileBindingTest.Config.class, FileContentController.class, ActorAccessor.class);
        context.registerBean(CurrentActorProvider.class, () -> () -> actor);
        context.refresh();
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        files = context.getBean(FileStorageService.class);
        mvc = MockMvcBuilders.standaloneSetup(context.getBean(FileContentController.class))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        id = files.upload(ImageValidationServiceTest.png(), OWNER).fileId();
    }

    @AfterEach void close() {
        if (jdbc != null) jdbc.execute("SHUTDOWN");
        context.close();
    }

    private void link() throws Exception {
        files.bind(id, 7, OWNER);
        var source = context.getBean(DataSource.class);
        new ResourceDatabasePopulator(new ClassPathResource("schema-h2.sql"),
                new ClassPathResource("schema-m2-h2.sql")).execute(source);
        jdbc.update("""
                INSERT INTO repair_order(id,order_no,reporter_id,worker_id,category_id,location_id,title,priority,status)
                VALUES(7,'A',42,81,1,1,'Test','NORMAL','ASSIGNED')
                """);
        jdbc.update("INSERT INTO order_attachment(order_id,file_id) VALUES(7,?)", id);
        var factory = new SqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setMapperLocations(new ClassPathResource("mapper/workorder/RepairOrderMapper.xml"),
                new ClassPathResource("mapper/workorder/OrderAttachmentMapper.xml"));
        var session = new SqlSessionTemplate(factory.getObject());
        var workers = mock(WorkerDirectoryPort.class);
        when(workers.findWorkerIdByUserId(45L)).thenReturn(Optional.of(81L));
        when(workers.findWorkerIdByUserId(46L)).thenReturn(Optional.of(82L));
        var scopes = mock(AdminCampusScopePort.class);
        when(scopes.hasCampusAccess(anyLong(), any())).thenReturn(true);
        context.getBeanFactory().registerSingleton("workers", workers);
        context.getBeanFactory().registerSingleton("access", new AttachmentAccessServiceImpl(
                session.getMapper(OrderAttachmentMapper.class), session.getMapper(RepairOrderMapper.class),
                scopes, context.getBeanProvider(WorkerDirectoryPort.class)));
    }

    private void denied(int code) throws Exception {
        assertEquals(code, assertThrows(BusinessException.class, () -> files.accessUrl(id, actor)).getCode());
        mvc.perform(get("/api/files/{id}/content", id)).andExpect(status().is(code));
    }

    @Test void missingAndUnbound() throws Exception {
        denied(404);
        id = Long.MAX_VALUE;
        denied(404);
    }

    @Test void missingAndThrowingProvider() throws Exception {
        files.bind(id, 7, OWNER);
        denied(503);
        context.getBeanFactory().registerSingleton("broken", (AttachmentAccessService) (file, user) -> {
            throw new IllegalStateException();
        });
        denied(503);
    }

    @ParameterizedTest
    @CsvSource({"42,REPORTER", "45,WORKER", "47,SYS_ADMIN", "48,LOGISTICS_ADMIN"})
    void authorizedContent(long user, String role) throws Exception {
        link();
        actor = new Actor(user, Set.of(role), false);
        var row = context.getBean(FileMetadataMapper.class).findById(id);
        try (var input = context.getBean(ReadableObjectStorageClient.class).open(row.getObjectKey())) {
            String url = files.accessUrl(id, actor);
            assertEquals("/api/files/" + id + "/content", url);
            mvc.perform(get(url)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(content().contentType(row.getMediaType())).andExpect(content().bytes(input.readAllBytes()));
            jdbc.update("DELETE FROM order_attachment WHERE file_id=?", id);
            mvc.perform(get(url)).andExpect(status().isForbidden());
        }
    }

    @ParameterizedTest
    @CsvSource({"2001,REPORTER", "46,WORKER", "49,REPORTER"})
    void ownershipOrRoleAloneDoesNotGrantAccess(long user, String role) throws Exception {
        link();
        actor = new Actor(user, Set.of(role), false);
        denied(403);
    }

    @Test void missingOrder() throws Exception {
        link();
        jdbc.update("DELETE FROM repair_order WHERE id=7");
        denied(403);
    }
}
