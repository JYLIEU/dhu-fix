package com.dhu.fix.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.dhu.fix.modules.system.controller.AuthController;
import com.dhu.fix.health.HealthController;
import java.util.List;

@Configuration
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true")
public class OpenApiConfig {
    @Bean OpenAPI projectOpenApi() {
        return new OpenAPI().info(new Info().title("DHU-FIX API").version("0.1.0-SNAPSHOT")
                .description("接口按当前启用的Controller自动生成。JSON成功响应为{code:200,message,data}；分页data为{records,total,page,size}，page从1开始，size默认20、最大100（由接口校验）。错误使用真实HTTP状态；当前错误体为{code,message,data:null}，traceId全链路尚未实现。CSV等二进制下载不使用JSON封装。角色及资源权限以服务端为准，Bearer标记仅表示需要认证。"))
                .components(new Components().addSecuritySchemes("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }

    @Bean OperationCustomizer authenticationDocumentation() {
        return (operation, handler) -> {
            boolean anonymous = handler.getBeanType() == HealthController.class
                    || (handler.getBeanType() == AuthController.class
                    && List.of("login", "register").contains(handler.getMethod().getName()));
            operation.setSecurity(anonymous ? List.of() : List.of(new SecurityRequirement().addList("bearerAuth")));
            return operation;
        };
    }
}
