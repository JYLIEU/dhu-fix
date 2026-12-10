package com.dhu.fix.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import org.springframework.http.MediaType;
import java.nio.charset.StandardCharsets;
import org.springframework.core.env.Environment;

@Configuration
@EnableWebSecurity
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
    @Bean SecurityFilterChain securityFilterChain(HttpSecurity http, JwtTokenService tokens, SysUserMapper users, Environment environment) throws Exception {
        http.csrf(csrf -> csrf.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e.authenticationEntryPoint((req,res,ex) -> { res.setStatus(401); res.setContentType(MediaType.APPLICATION_JSON_VALUE); res.getOutputStream().write("{\"code\":401,\"message\":\"未登录\",\"data\":null}".getBytes(StandardCharsets.UTF_8)); })
                .accessDeniedHandler((req,res,ex) -> { res.setStatus(403); res.setContentType(MediaType.APPLICATION_JSON_VALUE); res.getOutputStream().write("{\"code\":403,\"message\":\"无权限\",\"data\":null}".getBytes(StandardCharsets.UTF_8)); }))
            .authorizeHttpRequests(a -> {
                var docs = a.requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml", "/swagger-ui.html", "/swagger-ui/**");
                if (environment.getProperty("springdoc.api-docs.enabled", Boolean.class, false)) docs.permitAll();
                else docs.denyAll();
                a.requestMatchers(org.springframework.http.HttpMethod.GET, "/api/health/liveness", "/api/health/readiness").permitAll()
                    .requestMatchers("/api/auth/register", "/api/auth/login").permitAll().anyRequest().authenticated();
            })
            .addFilterBefore(new JwtAuthenticationFilter(tokens, users), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
