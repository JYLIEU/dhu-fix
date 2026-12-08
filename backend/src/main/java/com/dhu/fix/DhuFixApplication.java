package com.dhu.fix;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

// 登录由数据库 BCrypt 校验和 JWT 链路负责，不注册无关的默认内存用户。
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class DhuFixApplication {

    public static void main(String[] args) {
        SpringApplication.run(DhuFixApplication.class, args);
    }
}
