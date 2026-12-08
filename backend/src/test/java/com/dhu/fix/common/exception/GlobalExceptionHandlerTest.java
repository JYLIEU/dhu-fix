package com.dhu.fix.common.exception;

import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.common.result.PageResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BindException;
import org.springframework.validation.annotation.Validated;
import org.springframework.validation.beanvalidation.MethodValidationPostProcessor;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 只启动公共 MVC 测试上下文，不加载数据库、安全过滤器或其他成员模块。 */
class GlobalExceptionHandlerTest {
    private static AnnotationConfigWebApplicationContext context;
    private static MockMvc mvc;

    @Configuration
    @EnableWebMvc
    @Import(GlobalExceptionHandler.class)
    static class WebConfig implements WebMvcConfigurer {
        @Bean
        static MethodValidationPostProcessor methodValidation() {
            return new MethodValidationPostProcessor();
        }

        @Bean
        ValidatedProbe validatedProbe() {
            return new ValidatedProbe();
        }

        @Bean
        ProbeController probeController(ValidatedProbe probe) {
            return new ProbeController(probe);
        }

        @Override
        public void addResourceHandlers(ResourceHandlerRegistry registry) {
            registry.addResourceHandler("/assets/**")
                    .addResourceLocations("classpath:/m1-05a-static/");
        }
    }

    @Validated
    public static class ValidatedProbe {
        public void check(@Min(1) int value) {
        }
    }

    public record Payload(@NotBlank String name) {
    }

    public static class BindingForm {
        private Integer age;

        public Integer getAge() { return age; }
        public void setAge(Integer age) { this.age = age; }
    }

    @RestController
    static class ProbeController {
        private final ValidatedProbe probe;

        ProbeController(ValidatedProbe probe) {
            this.probe = probe;
        }

        @PostMapping(value = "/probe/json", consumes = MediaType.APPLICATION_JSON_VALUE)
        ApiResponse<Payload> json(@Valid @RequestBody Payload payload) {
            return ApiResponse.success(payload);
        }

        @GetMapping("/probe/required")
        ApiResponse<String> required(@RequestParam("name") String name) {
            return ApiResponse.success(name);
        }

        @GetMapping("/probe/number")
        ApiResponse<Integer> number(@RequestParam("value") int value) {
            return ApiResponse.success(value);
        }

        @GetMapping(value = "/probe/negotiated", produces = MediaType.APPLICATION_JSON_VALUE)
        ApiResponse<Void> negotiated() { return ApiResponse.success(); }

        @GetMapping("/probe/native-validation")
        ApiResponse<Integer> nativeValidation(@RequestParam("value") @Min(1) int value) {
            return ApiResponse.success(value);
        }

        @Min(1)
        @GetMapping("/probe/invalid-return")
        int invalidReturn() { return 0; }

        @GetMapping("/probe/bind")
        ApiResponse<Void> bind(HttpServletRequest request) throws BindException {
            // 通过真实 ServletRequestDataBinder 的绑定结果触发 BindException。
            ServletRequestDataBinder binder = new ServletRequestDataBinder(new BindingForm(), "form");
            binder.bind(request);
            binder.close();
            return ApiResponse.success();
        }

        @GetMapping("/probe/constraint")
        ApiResponse<Void> constraint(@RequestParam("value") int value) {
            probe.check(value);
            return ApiResponse.success();
        }

        @GetMapping("/probe/business/{code}")
        ApiResponse<Void> business(@PathVariable("code") int code) {
            throw new BusinessException(code, "业务操作冲突");
        }

        @GetMapping("/probe/business-internal")
        ApiResponse<Void> businessInternal() {
            throw new BusinessException(500, "SELECT password_hash FROM sys_user; TEST_INTERNAL_SENTINEL");
        }

        @GetMapping("/probe/unexpected")
        ApiResponse<Void> unexpected() {
            throw new IllegalStateException("SELECT password_hash FROM sys_user; TEST_INTERNAL_SENTINEL");
        }

        @GetMapping("/probe/success")
        ApiResponse<Map<String, String>> success() {
            return ApiResponse.success(Map.of("name", "ok"));
        }

        @GetMapping("/probe/empty")
        ApiResponse<Void> empty() {
            return ApiResponse.success();
        }

        @GetMapping("/probe/page")
        ApiResponse<PageResult<String>> page() {
            return ApiResponse.success(PageResult.of(List.of("one"), 1, 1, 20));
        }
    }

    @BeforeAll
    static void open() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(WebConfig.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @AfterAll
    static void close() {
        if (context != null) context.close();
    }

    @Test
    void unknownApiUsesRealNoHandlerFoundExceptionAnd404() throws Exception {
        MvcResult result = mvc.perform(get("/api/does-not-exist"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("资源不存在"))
                .andExpect(jsonPath("$.data").value(nullValue())).andReturn();
        assertInstanceOf(NoHandlerFoundException.class, result.getResolvedException());
    }

    @Test
    void unknownStaticResourceUsesRealNoResourceFoundExceptionAnd404() throws Exception {
        MvcResult result = mvc.perform(get("/assets/missing.png"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(404)).andReturn();
        assertInstanceOf(NoResourceFoundException.class, result.getResolvedException());
    }

    @Test
    void beanValidationReturns400() throws Exception {
        MvcResult result = mvc.perform(post("/probe/json").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400)).andReturn();
        assertInstanceOf(MethodArgumentNotValidException.class, result.getResolvedException());
    }

    @Test
    void dataBinderFailureReturns400() throws Exception {
        MvcResult result = mvc.perform(get("/probe/bind").param("age", "not-a-number"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400)).andReturn();
        assertEquals(BindException.class, result.getResolvedException().getClass());
    }

    @Test
    void methodConstraintViolationReturns400() throws Exception {
        MvcResult result = mvc.perform(get("/probe/constraint").param("value", "0"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400)).andReturn();
        assertInstanceOf(ConstraintViolationException.class, result.getResolvedException());
    }

    @Test
    void missingRequiredParameterReturns400() throws Exception {
        MvcResult result = mvc.perform(get("/probe/required"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400)).andReturn();
        assertInstanceOf(MissingServletRequestParameterException.class, result.getResolvedException());
    }

    @Test
    void malformedJsonReturns400WithoutParserDetails() throws Exception {
        mvc.perform(post("/probe/json").contentType(MediaType.APPLICATION_JSON).content("{TEST_INTERNAL_SENTINEL"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400))
                .andExpect(content().string(not(containsString("TEST_INTERNAL_SENTINEL"))));
    }

    @Test
    void parameterTypeMismatchReturns400WithoutRejectedValue() throws Exception {
        mvc.perform(get("/probe/number").param("value", "TEST_INTERNAL_SENTINEL"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400))
                .andExpect(content().string(not(containsString("TEST_INTERNAL_SENTINEL"))));
    }

    @Test
    void unsupportedHttpMethodReturns405AndAllowHeader() throws Exception {
        mvc.perform(put("/probe/required"))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value(405))
                .andExpect(header().string(HttpHeaders.ALLOW, containsString("GET")));
    }

    @Test
    void unsupportedContentTypeReturns415() throws Exception {
        mvc.perform(post("/probe/json").contentType(MediaType.TEXT_PLAIN).content("name=ok"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value(415));
    }

    @Test
    void unacceptableResponseTypeReturns406WithSafeJson() throws Exception {
        var result = mvc.perform(get("/probe/negotiated").accept(MediaType.TEXT_PLAIN))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(406)).andReturn();
        assertInstanceOf(HttpMediaTypeNotAcceptableException.class, result.getResolvedException());
    }

    @Test
    void nativeMethodInputValidationReturns400() throws Exception {
        var result = mvc.perform(get("/probe/native-validation").param("value", "0"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400)).andReturn();
        assertInstanceOf(HandlerMethodValidationException.class, result.getResolvedException());
        assertFalse(((HandlerMethodValidationException) result.getResolvedException()).isForReturnValue());
    }

    @Test
    void validNativeMethodInputStillSucceeds() throws Exception {
        mvc.perform(get("/probe/native-validation").param("value", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(1));
    }

    @Test
    void nativeReturnValidationRemainsSafe500() throws Exception {
        var result = mvc.perform(get("/probe/invalid-return"))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("系统繁忙，请稍后重试"))
                .andExpect(content().string(not(containsString("invalidReturn")))).andReturn();
        assertInstanceOf(HandlerMethodValidationException.class, result.getResolvedException());
        assertTrue(((HandlerMethodValidationException) result.getResolvedException()).isForReturnValue());
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 405, 409, 413, 415, 418, 422, 429, 500, 502, 503, 504})
    void knownBusinessErrorStatusesMatchBody(int code) throws Exception {
        mvc.perform(get("/probe/business/{code}", code))
                .andExpect(status().is(code)).andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 99, 200, 204, 302, 399, 600, 999})
    void invalidOrNonErrorBusinessCodeFallsBackTo500(int code) throws Exception {
        mvc.perform(get("/probe/business/{code}", code))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("系统繁忙，请稍后重试"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/probe/unexpected", "/probe/business-internal"})
    void internalErrorsReturnGeneric500AndNoSensitiveDetails(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("系统繁忙，请稍后重试"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$", aMapWithSize(3)))
                .andExpect(content().string(not(containsString("SELECT"))))
                .andExpect(content().string(not(containsString("password_hash"))))
                .andExpect(content().string(not(containsString("TEST_INTERNAL_SENTINEL"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    void successEnvelopeRemainsUnchanged() throws Exception {
        mvc.perform(get("/probe/success")).andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(3)))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("操作成功"))
                .andExpect(jsonPath("$.data.name").value("ok"));
    }

    @Test
    void nullSuccessRemainsUnchanged() throws Exception {
        mvc.perform(get("/probe/empty")).andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(3)))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void pageEnvelopeRemainsUnchanged() throws Exception {
        mvc.perform(get("/probe/page")).andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(3)))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data", aMapWithSize(4)))
                .andExpect(jsonPath("$.data.records[0]").value("one"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(20));
    }
}
