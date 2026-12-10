package com.dhu.fix.security;

import com.dhu.fix.common.result.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private final ObjectMapper json = new ObjectMapper();
    private final JwtTokenService tokens;
    private final SysUserMapper users;

    public JwtAuthenticationFilter(JwtTokenService tokens, SysUserMapper users) {
        this.tokens = tokens;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(request, response);
            return;
        }

        Claims claims;
        long userId;
        long authVersion;
        try {
            claims = tokens.parse(header.substring(7));
            userId = Long.parseLong(claims.getSubject());
            Number version = claims.get("auth_version", Number.class);
            if (userId <= 0 || claims.getExpiration() == null
                    || !(version instanceof Integer || version instanceof Long) || version.longValue() < 0) {
                throw new MalformedJwtException("Missing or invalid identity claims");
            }
            authVersion = version.longValue();
        } catch (JwtException | IllegalArgumentException invalidCredential) {
            // 只将 Token 解析及身份声明错误视作无效凭证，后续查询异常不进入此分支。
            SecurityContextHolder.clearContext();
            chain.doFilter(request, response);
            return;
        } catch (RuntimeException unexpected) {
            serverError(response, 500, "系统繁忙，请稍后重试", unexpected);
            return;
        }

        try {
            var user = users.findById(userId);
            if (user == null || !"ENABLED".equals(user.getStatus()) || authVersion != user.getAuthVersion()) {
                SecurityContextHolder.clearContext();
            } else {
                var authorities = users.findRoleCodes(userId).stream()
                        .map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new UsernamePasswordAuthenticationToken(claims, null, authorities));
                SecurityContextHolder.setContext(context);
            }
        } catch (DataAccessException dependencyFailure) {
            serverError(response, 503, "认证依赖暂不可用，请稍后重试", dependencyFailure);
            return;
        } catch (RuntimeException unexpected) {
            serverError(response, 500, "系统繁忙，请稍后重试", unexpected);
            return;
        }
        // 下游 Controller/业务异常由原有链路处理，不纳入认证异常捕获范围。
        chain.doFilter(request, response);
    }

    private void serverError(HttpServletResponse response, int status, String message, RuntimeException failure)
            throws IOException {
        SecurityContextHolder.clearContext();
        log.error("JWT_AUTHENTICATION_FAILED status={} failureType={}", status, failure.getClass().getSimpleName());
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        json.writeValue(response.getOutputStream(), ApiResponse.error(status, message));
    }
}
