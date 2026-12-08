package com.dhu.fix.modules.files.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties("dhu-fix.files")
public record FileStorageProperties(boolean enabled, URI endpoint, String bucket,
                                    Long maxPixels, Duration unboundTtl) {
    public static final long MAX_ORIGINAL_BYTES = 5L * 1024 * 1024;
    public static final int MAX_OUTPUT_EDGE = 1600;

    public void validateForUpload() {
        if (maxPixels == null || maxPixels <= 0 || unboundTtl == null
                || unboundTtl.isZero() || unboundTtl.isNegative()) {
            throw new IllegalStateException("文件模块必须配置正数像素上限和未绑定有效期");
        }
        if (endpoint == null || endpoint.getHost() == null
                || !("https".equals(endpoint.getScheme()) || "http".equals(endpoint.getScheme()))
                || endpoint.getUserInfo() != null || endpoint.getQuery() != null
                || endpoint.getFragment() != null || bucket == null
                || !bucket.matches("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]")) {
            throw new IllegalStateException("文件模块必须配置有效存储地址和桶名称");
        }
    }
}
