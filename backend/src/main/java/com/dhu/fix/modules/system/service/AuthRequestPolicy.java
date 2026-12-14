package com.dhu.fix.modules.system.service;

import com.dhu.fix.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;

@Component
public class AuthRequestPolicy implements WebMvcConfigurer {
    private static final String USER = AuthRequestPolicy.class.getName() + ".user";
    private static final String START = AuthRequestPolicy.class.getName() + ".start";
    private final AuthRateLimitGateway limits;
    private final M1OutcomeAudit audit;
    private final long loginWindow;
    private final int loginMax;
    private final long registerWindow;
    private final int registerMax;

    public AuthRequestPolicy(AuthRateLimitGateway limits, M1OutcomeAudit audit,
                             @Value("${dhu-fix.auth.login-window-seconds:60}") long loginWindow,
                             @Value("${dhu-fix.auth.login-max-count:5}") int loginMax,
                             @Value("${dhu-fix.auth.register-window-seconds:60}") long registerWindow,
                             @Value("${dhu-fix.auth.register-max-count:5}") int registerMax) {
        this.limits = limits;
        this.audit = audit;
        this.loginWindow = loginWindow;
        this.loginMax = loginMax;
        this.registerWindow = registerWindow;
        this.registerMax = registerMax;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AuthAttempt("AUTH_LOGIN")).addPathPatterns("/api/auth/login");
        registry.addInterceptor(new AuthAttempt("AUTH_REGISTER")).addPathPatterns("/api/auth/register");
    }

    public void checkAccount(String username) {
        String normalized = Normalizer.normalize(username, Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            limits.loginAccount(HexFormat.of().formatHex(hash), loginWindow, loginMax);
        } catch (NoSuchAlgorithmException failure) {
            throw new BusinessException(503, "限流服务暂不可用");
        }
    }

    public void verified(HttpServletRequest request, long userId) {
        request.setAttribute(USER, userId);
    }

    private final class AuthAttempt implements HandlerInterceptor {
        private final String action;

        AuthAttempt(String action) { this.action = action; }

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            if (!"POST".equals(request.getMethod())) return true;
            long start = System.nanoTime();
            request.setAttribute(START, start);
            try {
                String ip = request.getRemoteAddr();
                if (ip == null || ip.isBlank()) throw new BusinessException(503, "限流服务暂不可用");
                if ("AUTH_LOGIN".equals(action)) limits.loginIp(ip, loginWindow, loginMax);
                else limits.registerIp(ip, registerWindow, registerMax);
                return true;
            } catch (RuntimeException failure) {
                // Spring does not invoke afterCompletion when this interceptor rejects preHandle.
                audit.record(action, "SYS_USER", null, null, start, failure.getClass().getSimpleName());
                throw failure;
            }
        }

        @Override
        public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                    Object handler, Exception ex) {
            if (!(request.getAttribute(START) instanceof Long start)) return;
            Long user = (Long) request.getAttribute(USER);
            boolean success = ex == null && response.getStatus() == 200 && user != null;
            audit.record(action, "SYS_USER", success ? user : null, success ? user : null, start,
                    success ? null : ex == null ? "HTTP_" + response.getStatus() : ex.getClass().getSimpleName());
        }
    }
}
