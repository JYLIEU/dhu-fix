package com.dhu.fix.modules.files.service;

import com.dhu.fix.modules.files.mapper.FileMetadataMapper;
import com.dhu.fix.modules.files.storage.ObjectStorageClient;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(prefix = "dhu-fix.files", name = {"enabled", "cleanup-enabled"}, havingValue = "true")
public class ExpiredFileCleanup {
    private static final Logger log = LoggerFactory.getLogger(ExpiredFileCleanup.class);
    private final FileMetadataMapper metadata;
    private final ObjectStorageClient storage;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final long delayMillis;
    // Private scheduling avoids enabling unrelated modules' scheduled jobs.
    private final java.util.concurrent.ScheduledExecutorService timer =
            Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "m1-file-cleanup"));

    public ExpiredFileCleanup(FileMetadataMapper metadata, ObjectStorageClient storage, Clock clock,
                              PlatformTransactionManager manager,
                              @Value("${dhu-fix.files.cleanup-interval-ms:3600000}") long delayMillis) {
        this.metadata = metadata;
        this.storage = storage;
        this.clock = clock;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.delayMillis = delayMillis;
        if (delayMillis <= 0) throw new IllegalArgumentException("文件清理间隔必须为正数");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        timer.scheduleWithFixedDelay(() -> {
            try {
                sweep();
            } catch (RuntimeException failure) {
                log.error("FILE_CLEANUP_SCAN_FAILED", failure);
            }
        }, delayMillis, delayMillis, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void stop() {
        timer.shutdown();
    }

    public void sweep() {
        var cutoff = clock.instant();
        long cursor = 0;
        while (!timer.isShutdown()) {
            var ids = metadata.expiredIds(cutoff, cursor);
            if (ids.isEmpty()) return;
            for (long id : ids) {
                if (timer.isShutdown()) return;
                cursor = id;
                try {
                    transaction.executeWithoutResult(status -> {
                        var row = metadata.lockById(id);
                        if (row == null || !"UNBOUND".equals(row.getBindingState())
                                || row.getBoundOrderId() != null || row.getExpiresAt().isAfter(cutoff)) return;
                        // Hold the same lock as bind. deleteIfExists permits retry after a failed commit.
                        storage.delete(row.getObjectKey());
                        if (metadata.deleteExpired(id, cutoff) != 1) {
                            throw new IllegalStateException("过期文件元数据删除失败");
                        }
                    });
                } catch (RuntimeException failure) {
                    log.error("FILE_CLEANUP_RETRY fileId={} cause={}", id, failure.getClass().getSimpleName());
                }
            }
        }
    }
}
