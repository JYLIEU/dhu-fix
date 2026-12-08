package com.dhu.fix.modules.files.config;

import com.dhu.fix.modules.files.mapper.FileMetadataMapper;
import com.dhu.fix.modules.files.service.FileMetadataWriter;
import com.dhu.fix.modules.files.service.FileUploadService;
import com.dhu.fix.modules.files.service.ImageValidationService;
import com.dhu.fix.modules.files.storage.MinioObjectStorageClient;
import com.dhu.fix.modules.files.storage.ObjectStorageClient;
import io.minio.MinioClient;
import jakarta.servlet.MultipartConfigElement;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import org.springframework.util.unit.DataSize;

@Configuration
@ConditionalOnProperty(prefix = "dhu-fix.files", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(FileStorageProperties.class)
public class MinioStorageConfig {
    @Bean
    MultipartConfigElement fileMultipartConfig() {
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(DataSize.ofMegabytes(5));
        // 单文件请求额外预留 multipart 边界和头部空间，工单级数量由 M2 控制。
        factory.setMaxRequestSize(DataSize.ofMegabytes(6));
        return factory.createMultipartConfig();
    }

    @Bean
    ObjectStorageClient objectStorageClient(FileStorageProperties properties) {
        properties.validateForUpload();
        // 凭据仅从进程环境变量读取，不接受 YAML 默认值，也不存放在属性对象中。
        String accessKey = System.getenv("MINIO_ACCESS_KEY");
        String secretKey = System.getenv("MINIO_SECRET_KEY");
        if (accessKey == null || accessKey.isBlank() || secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException("启用文件模块必须设置 MinIO 凭据环境变量");
        }
        MinioClient client = MinioClient.builder().endpoint(properties.endpoint().toString())
                .credentials(accessKey, secretKey).build();
        client.setTimeout(10_000, 30_000, 30_000);
        MinioObjectStorageClient storage = new MinioObjectStorageClient(client, properties.bucket());
        storage.verifyPrivateBucket();
        return storage;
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
    FileUploadService fileUploadService(ObjectStorageClient storage, ImageValidationService images,
                                        FileMetadataWriter writer, FileStorageProperties properties, Clock clock) {
        return new FileUploadService(storage, images, writer, properties.unboundTtl(), clock);
    }
}
