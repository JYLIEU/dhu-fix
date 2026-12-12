package com.dhu.fix.modules.files;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.CurrentActorProvider;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.exception.GlobalExceptionHandler;
import com.dhu.fix.modules.files.controller.FileController;
import com.dhu.fix.modules.files.controller.FileUploadExceptionHandler;
import com.dhu.fix.modules.files.service.FileUploadService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FileControllerTest {
    private AnnotationConfigApplicationContext context;
    private MockMvc mvc;
    private Actor currentActor;

    @BeforeEach void open() {
        context = new AnnotationConfigApplicationContext(FileStorageServiceTest.TestConfig.class);
        currentActor = FileStorageServiceTest.OWNER;
        DefaultListableBeanFactory actors = new DefaultListableBeanFactory();
        actors.registerSingleton("testActor", (CurrentActorProvider) () -> {
            if (currentActor == null) throw new BusinessException(401, "未登录");
            return currentActor;
        });
        FileController controller = new FileController(context.getBean(FileUploadService.class),
                new ActorAccessor(actors.getBeanProvider(CurrentActorProvider.class)));
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new FileUploadExceptionHandler(), new GlobalExceptionHandler()).build();
    }

    @AfterEach void close() {
        if (context != null) {
            new JdbcTemplate(context.getBean(DataSource.class)).execute("SHUTDOWN");
            context.close();
        }
    }

    @Test void returnsOnlyFileInfoAndIgnoresForgedOwnerOrSystemParameters() throws Exception {
        mvc.perform(multipart("/api/files/upload").file(ImageValidationServiceTest.png())
                        .param("owner_id", "9999").param("userId", "9999").param("system", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.fileId").isNumber())
                .andExpect(jsonPath("$.data.mediaType").value("image/png"))
                .andExpect(jsonPath("$.data.size").isNumber())
                .andExpect(jsonPath("$.data.url").doesNotExist());
        JdbcTemplate jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        assertEquals(2001L, jdbc.queryForObject("SELECT owner_id FROM file_metadata", Long.class));
    }

    @Test void requiresTrustedActor() throws Exception {
        currentActor = null;
        mvc.perform(multipart("/api/files/upload").file(ImageValidationServiceTest.png()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        assertTrue(context.getBean(FileStorageServiceTest.TestStorage.class).objects.isEmpty());
    }

    @Test void missingFileReturnsUnifiedBadRequest() throws Exception {
        mvc.perform(multipart("/api/files/upload"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
    }

    @Test void oversizedFileReturnsUnified413BeforeStorage() throws Exception {
        var file = new org.springframework.mock.web.MockMultipartFile("file", new byte[5 * 1024 * 1024 + 1]);
        mvc.perform(multipart("/api/files/upload").file(file))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value(413));
        assertTrue(context.getBean(FileStorageServiceTest.TestStorage.class).objects.isEmpty());
    }

    @Test void hasNoFileReadOrUrlEndpoint() throws Exception {
        // 本用例验证文件控制器路由缺失；公共 Advice 将 NoHandlerFound 转为 500，
        // 不在文件阶段修改该公共行为，使用仅注册文件控制器的路由探针保持 404 断言。
        DefaultListableBeanFactory actors = new DefaultListableBeanFactory();
        actors.registerSingleton("testActor", (CurrentActorProvider) () -> currentActor);
        MockMvc routes = MockMvcBuilders.standaloneSetup(new FileController(context.getBean(FileUploadService.class),
                new ActorAccessor(actors.getBeanProvider(CurrentActorProvider.class)))).build();
        routes.perform(get("/api/files/1/url")).andExpect(status().isNotFound())
                .andExpect(result -> assertNull(result.getHandler()));
    }
}
