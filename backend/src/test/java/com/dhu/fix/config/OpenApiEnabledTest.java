package com.dhu.fix.config;

import com.dhu.fix.DhuFixApplication;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.*;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.beans.factory.annotation.Qualifier;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=DhuFixApplication.class, properties={
    "spring.datasource.url=jdbc:h2:mem:openapi_enabled;DB_CLOSE_DELAY=-1", "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa", "spring.datasource.password=", "spring.sql.init.mode=never",
    "dhu-fix.security.jwt.secret=openapi-test-only-secret-at-least-32-characters",
    "dhu-fix.dev-actor.enabled=false", "dhu-fix.files.enabled=false", "dhu-fix.m4.scheduling.enabled=false",
    "springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true"})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners({ServletTestExecutionListener.class,DependencyInjectionTestExecutionListener.class,DirtiesContextTestExecutionListener.class})
class OpenApiEnabledTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;
    private JsonNode specification() throws Exception {
        return json.readTree(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }
    @Test void specificationCoversEveryEnabledApiMappingAndAuthentication() throws Exception {
        var doc=specification(); var paths=doc.path("paths");
        var expected=new TreeSet<String>(); var actual=new TreeSet<String>();
        mappings.getHandlerMethods().forEach((mapping,handler)-> {
            if(handler.getBeanType().getPackageName().startsWith("com.dhu.fix"))
                for(String path:mapping.getPatternValues()) if(path.startsWith("/api/"))
                    for(var method:mapping.getMethodsCondition().getMethods()) expected.add(method.name().toLowerCase()+" "+path);
        });
        Set<String> anonymous=Set.of("post /api/auth/login","post /api/auth/register","get /api/health/liveness","get /api/health/readiness");
        paths.fields().forEachRemaining(path->path.getValue().fields().forEachRemaining(op->{
            actual.add(op.getKey()+" "+path.getKey());
            if(anonymous.contains(op.getKey()+" "+path.getKey())) assertTrue(op.getValue().path("security").isEmpty());
            else assertTrue(op.getValue().path("security").get(0).has("bearerAuth"));
        }));
        assertFalse(expected.isEmpty());assertEquals(expected,actual);
        assertEquals("bearer",doc.at("/components/securitySchemes/bearerAuth/scheme").asText());
        assertEquals("http",doc.at("/components/securitySchemes/bearerAuth/type").asText());
        System.out.println("OPENAPI_ENABLED_OPERATIONS="+actual.size()+" PATHS="+paths.size());
    }
    @Test void requestAndResponseSchemasMatchActualDtosWithoutCredentialConfiguration() throws Exception {
        var doc=specification();var schemas=doc.at("/components/schemas");
        assertTrue(schemas.path("LoginRequest").path("properties").has("username"));
        assertTrue(schemas.path("LoginRequest").path("properties").has("password"));
        assertTrue(schemas.path("LoginTokenVO").path("properties").has("accessToken"));
        assertTrue(schemas.path("CurrentUserVO").path("properties").has("roles"));
        assertTrue(doc.toString().contains("records"));assertTrue(doc.toString().contains("total"));
        String text=doc.toString();
        assertFalse(text.contains("openapi-test-only-secret"));assertFalse(text.contains("jdbc:h2:"));
        assertFalse(text.contains("passwordHash"));assertFalse(text.contains("MINIO_SECRET_KEY"));
        assertTrue(doc.at("/paths/~1api~1auth~1login/post/requestBody").isObject());
        assertTrue(doc.at("/paths/~1api~1statistics~1export/get/responses/200").isObject());
    }
    @Test void uiAndConfigurationAreReachableButBusinessStillRequiresAuthentication() throws Exception {
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.persistAuthorization").value(false));
        mvc.perform(get("/v3/api-docs.yaml")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }
}
