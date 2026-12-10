package com.dhu.fix.modules.files;

import com.dhu.fix.modules.files.config.FileStorageProperties;
import com.dhu.fix.modules.files.config.MinioStorageConfig;
import com.dhu.fix.modules.files.controller.FileController;
import com.dhu.fix.modules.files.service.FileUploadService;
import com.dhu.fix.modules.files.storage.ObjectStorageClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.net.URI;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class FileModuleConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(MinioStorageConfig.class, FileController.class);

    @Test void defaultDisabledNeedsNoCredentialsAndExposesNoUploadService() {
        runner.run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals(0, context.getBeansOfType(ObjectStorageClient.class).size());
            assertEquals(0, context.getBeansOfType(FileUploadService.class).size());
            assertEquals(0, context.getBeansOfType(FileController.class).size());
        });
    }

    @Test void explicitlyDisabledIsSafeEvenWithEmptyParameters() {
        runner.withPropertyValues("dhu-fix.files.enabled=false", "dhu-fix.files.endpoint=",
                "dhu-fix.files.max-pixels=", "dhu-fix.files.unbound-ttl=").run(context -> {
            assertNull(context.getStartupFailure());
            assertTrue(context.getBeansOfType(FileUploadService.class).isEmpty());
        });
    }

    @Test void enabledWithoutRequiredParametersFailsClosed() {
        runner.withPropertyValues("dhu-fix.files.enabled=true").run(context ->
                assertNotNull(context.getStartupFailure()));
    }

    @Test void validatesExplicitPixelLimitTtlEndpointAndBucket() {
        URI endpoint = URI.create("http://127.0.0.1:9000");
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, endpoint, "private-files", null, Duration.ofHours(1)).validateForUpload());
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, endpoint, "private-files", 100L, null).validateForUpload());
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, endpoint, "private-files", 0L, Duration.ofHours(1)).validateForUpload());
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, endpoint, "private-files", 100L, Duration.ZERO).validateForUpload());
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, URI.create("http://user:password@host"), "private-files", 100L, Duration.ofHours(1)).validateForUpload());
        assertDoesNotThrow(() -> new FileStorageProperties(true, endpoint, "private-files", 100L, Duration.ofHours(1)).validateForUpload());
    }
}
