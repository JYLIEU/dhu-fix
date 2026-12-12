package com.dhu.fix.modules.files.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;

@ConfigurationProperties("dhu-fix.files")
public record FileStorageProperties(boolean enabled, Path rootDirectory,
                                    Long maxPixels, Duration unboundTtl) {
    public static final long MAX_ORIGINAL_BYTES = 5L * 1024 * 1024;
    public static final int MAX_OUTPUT_EDGE = 1600;

    public void validateForUpload() {
        if (rootDirectory == null || rootDirectory.toString().isBlank()
                || maxPixels == null || maxPixels <= 0
                || unboundTtl == null || unboundTtl.isZero() || unboundTtl.isNegative()) {
            throw new IllegalStateException("文件模块必须配置私有存储目录、正数像素上限和未绑定有效期");
        }
        Path normalized = rootDirectory.toAbsolutePath().normalize();
        if (normalized.getParent() == null) {
            throw new IllegalStateException("文件存储目录不能是文件系统根目录");
        }
        String path = normalized.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
        if (path.contains("/src/main/resources/static")
                || path.contains("/src/main/resources/public")
                || path.contains("/frontend/public")
                || path.contains("/frontend/dist")) {
            throw new IllegalStateException("文件存储目录不得位于Web静态资源目录");
        }
    }
}
