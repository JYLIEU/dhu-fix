package com.dhu.fix.modules.files;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.modules.files.config.FileStorageProperties;
import com.dhu.fix.modules.files.config.LocalDiskStorageConfig;
import com.dhu.fix.modules.files.controller.FileController;
import com.dhu.fix.modules.files.mapper.FileMetadataMapper;
import com.dhu.fix.modules.files.service.FileUploadService;
import com.dhu.fix.modules.files.service.FileStorageServiceImpl;
import com.dhu.fix.modules.files.service.ExpiredFileCleanup;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.files.storage.LocalDiskObjectStorageClient;
import com.dhu.fix.modules.files.storage.ObjectStorageClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class FileModuleConfigurationTest {
    @TempDir Path tempDirectory;

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(LocalDiskStorageConfig.class, FileController.class,
                    FileStorageServiceImpl.class, ExpiredFileCleanup.class);

    @Test void defaultDisabledNeedsNoDatabaseOrStorageDirectoryAndExposesNoUploadService() {
        runner.run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals(0, context.getBeansOfType(ObjectStorageClient.class).size());
            assertEquals(0, context.getBeansOfType(FileUploadService.class).size());
            assertEquals(0, context.getBeansOfType(FileController.class).size());
            assertTrue(context.getBeansOfType(FileStorageService.class).isEmpty());
            assertTrue(context.getBeansOfType(ExpiredFileCleanup.class).isEmpty());
        });
    }

    @Test void explicitlyDisabledIsSafeEvenWithEmptyParameters() {
        runner.withPropertyValues("dhu-fix.files.enabled=false", "dhu-fix.files.root-directory=",
                "dhu-fix.files.max-pixels=", "dhu-fix.files.unbound-ttl=").run(context -> {
            assertNull(context.getStartupFailure());
            assertTrue(context.getBeansOfType(FileUploadService.class).isEmpty());
        });
    }

    @Test void enabledWithoutRequiredParametersFailsClosed() {
        runner.withPropertyValues("dhu-fix.files.enabled=true").run(context ->
                assertNotNull(context.getStartupFailure()));
    }

    @Test void enabledRegistersLocalDiskStorageAndUploadServiceWithoutExternalStorage() {
        runner.withBean(FileMetadataMapper.class, () -> mock(FileMetadataMapper.class))
                .withBean(ActorAccessor.class, () -> mock(ActorAccessor.class))
                .withBean(Clock.class, Clock::systemUTC)
                .withPropertyValues(
                        "dhu-fix.files.enabled=true",
                        "dhu-fix.files.root-directory=" + tempDirectory.resolve("private-files"),
                        "dhu-fix.files.max-pixels=4000000",
                        "dhu-fix.files.unbound-ttl=PT2H")
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    assertEquals(1, context.getBeansOfType(ObjectStorageClient.class).size());
                    assertEquals(1, context.getBeansOfType(LocalDiskObjectStorageClient.class).size());
                    assertEquals(1, context.getBeansOfType(FileUploadService.class).size());
                    assertEquals(1, context.getBeansOfType(FileStorageService.class).size());
                    assertTrue(context.getBeansOfType(ExpiredFileCleanup.class).isEmpty());
                    assertTrue(java.nio.file.Files.isDirectory(tempDirectory.resolve("private-files/uploads")));
                });
    }

    @Test void validatesPositivePixelLimitAndUnboundTtlAndNonRootDirectory() {
        Path root = tempDirectory.resolve("private-files");
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, root, null, Duration.ofHours(1)).validateForUpload());
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, root, 100L, null).validateForUpload());
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, root, 0L, Duration.ofHours(1)).validateForUpload());
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, root, 100L, Duration.ZERO).validateForUpload());
        assertThrows(IllegalStateException.class,
                () -> new FileStorageProperties(true, Path.of(root.getRoot().toString()), 100L, Duration.ofHours(1)).validateForUpload());
        assertDoesNotThrow(() -> new FileStorageProperties(true, root, 100L, Duration.ofHours(1)).validateForUpload());
    }
}
