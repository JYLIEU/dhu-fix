package com.dhu.fix.modules.files.config;

import com.dhu.fix.modules.files.mapper.FileMetadataMapper;
import com.dhu.fix.modules.files.service.FileMetadataWriter;
import com.dhu.fix.modules.files.service.FileUploadService;
import com.dhu.fix.modules.files.service.ImageValidationService;
import com.dhu.fix.modules.files.storage.LocalDiskObjectStorageClient;
import jakarta.servlet.MultipartConfigElement;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

import java.time.Clock;

@Configuration
@ConditionalOnProperty(prefix = "dhu-fix.files", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(FileStorageProperties.class)
public class LocalDiskStorageConfig {
    @Bean
    MultipartConfigElement fileMultipartConfig() {
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(DataSize.ofMegabytes(5));
        // 单文件请求额外预留 multipart 边界和头部空间，工单级数量由 M2 控制。
        factory.setMaxRequestSize(DataSize.ofMegabytes(6));
        return factory.createMultipartConfig();
    }

    @Bean
    LocalDiskObjectStorageClient localDiskObjectStorageClient(FileStorageProperties properties) {
        properties.validateForUpload();
        return new LocalDiskObjectStorageClient(properties.rootDirectory());
    }

    @Bean
    ImageValidationService imageValidationService(FileStorageProperties properties) {
        return new ImageValidationService(properties.maxPixels());
    }

    @Bean
    FileMetadataWriter fileMetadataWriter(FileMetadataMapper mapper) {
        return new FileMetadataWriter(mapper);
    }

    @Bean
    FileUploadService fileUploadService(LocalDiskObjectStorageClient storage, ImageValidationService images,
                                        FileMetadataWriter writer, FileStorageProperties properties, Clock clock) {
        return new FileUploadService(storage, images, writer, properties.unboundTtl(), clock);
    }
}
