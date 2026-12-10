package com.dhu.fix.config;

import com.dhu.fix.DhuFixApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.*;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.context.ApplicationContext;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=DhuFixApplication.class, properties={
    "spring.datasource.url=jdbc:h2:mem:openapi_disabled;DB_CLOSE_DELAY=-1", "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa", "spring.datasource.password=", "spring.sql.init.mode=never",
    "dhu-fix.security.jwt.secret=openapi-test-only-secret-at-least-32-characters",
    "dhu-fix.dev-actor.enabled=false", "dhu-fix.files.enabled=false", "dhu-fix.m4.scheduling.enabled=false"})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners({ServletTestExecutionListener.class,DependencyInjectionTestExecutionListener.class,DirtiesContextTestExecutionListener.class})
class OpenApiDisabledTest {
    @Autowired MockMvc mvc;
    @Autowired ApplicationContext context;
    @Test void defaultConfigurationDisablesDocumentationIncludingUiAndYaml() throws Exception {
        assertFalse(context.getEnvironment().getProperty("springdoc.api-docs.enabled",Boolean.class,true));
        assertFalse(context.getEnvironment().getProperty("springdoc.swagger-ui.enabled",Boolean.class,true));
        assertTrue(context.getBeansOfType(OpenApiConfig.class).isEmpty());
        for(String path:new String[]{"/v3/api-docs","/v3/api-docs.yaml","/v3/api-docs/swagger-config","/swagger-ui.html","/swagger-ui/index.html"})
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/health/liveness")).andExpect(status().isOk());
    }
}
