package com.dhu.fix.modules.stub;

import org.springframework.test.context.ActiveProfilesResolver;
import org.springframework.util.StringUtils;

/**
 * 默认激活 H2 的 "test" profile；当指定 -Dm4.it.profile=mysql-m4 时切换为 MySQL 8 实测 profile。
 */
public class M4ActiveProfilesResolver implements ActiveProfilesResolver {

    @Override
    public String[] resolve(Class<?> testClass) {
        String configured = System.getProperty("m4.it.profile");
        if (!StringUtils.hasText(configured)) {
            return new String[]{"test"};
        }
        return switch (configured.trim()) {
            case "test" -> new String[]{"test"};
            case "mysql-m4" -> new String[]{"mysql-m4"};
            default -> throw new IllegalArgumentException("m4.it.profile must be test or mysql-m4");
        };
    }
}
