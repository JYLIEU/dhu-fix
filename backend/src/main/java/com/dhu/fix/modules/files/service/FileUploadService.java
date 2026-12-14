package com.dhu.fix.modules.files.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.contracts.FileInfo;
import com.dhu.fix.modules.files.entity.FileMetadata;
import com.dhu.fix.modules.files.storage.ObjectStorageClient;
import com.dhu.fix.modules.system.service.M1OutcomeAudit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

public class FileUploadService {
    private static final Logger log = LoggerFactory.getLogger(FileUploadService.class);
    private final SecureRandom random = new SecureRandom();
    private final ObjectStorageClient storage;
    private final ImageValidationService images;
    private final FileMetadataWriter writer;
    private final Duration unboundTtl;
    private final Clock clock;

    public FileUploadService(ObjectStorageClient storage, ImageValidationService images,
                             FileMetadataWriter writer, Duration unboundTtl, Clock clock) {
        if (unboundTtl == null || unboundTtl.isNegative() || unboundTtl.isZero()) {
            throw new IllegalArgumentException("未绑定有效期必须为正数");
        }
        this.storage = storage;
        this.images = images;
        this.writer = writer;
        this.unboundTtl = unboundTtl;
        this.clock = clock;
    }

    /** 上传为独立请求，禁止加入工单事务；元数据独立提交后才返回成功。 */
    @Transactional(propagation = Propagation.NEVER)
    public FileInfo upload(MultipartFile file, Actor actor) {
        if (actor == null || actor.userId() == null || actor.userId() <= 0 || actor.system()) {
            throw new BusinessException(401, "文件上传需要真实用户身份");
        }
        var image = images.process(file);
        byte[] nonce = new byte[32];
        random.nextBytes(nonce);
        String key = "uploads/" + HexFormat.of().formatHex(nonce) + image.extension();
        Instant now = clock.instant();
        FileMetadata metadata = new FileMetadata();
        metadata.setOwnerId(actor.userId());
        metadata.setObjectKey(key);
        metadata.setMediaType(image.mediaType());
        metadata.setSize(image.content().length);
        metadata.setBindingState("UNBOUND");
        metadata.setExpiresAt(now.plus(unboundTtl));
        metadata.setCreatedAt(now);
        metadata.setUpdatedAt(now);
        try {
            storage.put(key, image.content(), image.mediaType());
            return writer.save(metadata);
        } catch (RuntimeException failure) {
            String trace = M1OutcomeAudit.traceId();
            // 上传超时也可能已在存储端落对象，使用本次随机 Key 尝试幂等删除。
            try {
                storage.delete(key);
            } catch (RuntimeException deleteFailure) {
                log.error("FILE_UPLOAD_COMPENSATION_FAILED traceId={} ownerId={} uploadFailureType={} deleteFailureType={}",
                        trace, actor.userId(), failure.getClass().getSimpleName(), deleteFailure.getClass().getSimpleName());
            }
            log.warn("FILE_UPLOAD_FAILED traceId={} ownerId={} failureType={}",
                    trace, actor.userId(), failure.getClass().getSimpleName());
            throw new BusinessException(503, "文件上传失败，请稍后重试");
        }
    }
}
