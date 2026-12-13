package com.dhu.fix.modules.stub;

import org.springframework.test.context.ActiveProfilesResolver;
import org.springframework.util.StringUtils;

/**
 * 默认激活 H2 的 "test" profile；当指定 -Dm3.it.profile=mysql-m3 时切换为 MySQL 8 实测 profile。
 * <p>
 * 使用前需先在本地 MySQL 8 执行 sql/migrations 下的全部迁移脚本（按 01→04 顺序），
 * 并设置环境变量 M3_MYSQL_USERNAME / M3_MYSQL_PASSWORD。
 */
public class M3ActiveProfilesResolver implements ActiveProfilesResolver {

    @Override
    public String[] resolve(Class<?> testClass) {
        String configured = System.getProperty("m3.it.profile");
        if (!StringUtils.hasText(configured)) {
            return new String[]{"test"};
        }
        return switch (configured.trim()) {
            case "test" -> new String[]{"test"};
            case "mysql-m3" -> new String[]{"mysql-m3"};
            default -> throw new IllegalArgumentException("m3.it.profile must be test or mysql-m3");
        };
    }
}
