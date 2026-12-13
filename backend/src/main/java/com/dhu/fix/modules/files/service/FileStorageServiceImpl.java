package com.dhu.fix.modules.files.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.contracts.FileInfo;
import com.dhu.fix.modules.files.contracts.FileStorageService;
import com.dhu.fix.modules.files.entity.FileMetadata;
import com.dhu.fix.modules.files.mapper.FileMetadataMapper;
import com.dhu.fix.modules.files.storage.ReadableObjectStorageClient;
import com.dhu.fix.modules.workorder.contracts.AttachmentAccessService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;

@Service
@ConditionalOnProperty(prefix = "dhu-fix.files", name = "enabled", havingValue = "true")
public class FileStorageServiceImpl implements FileStorageService, FileContentReader {
    private final ObjectProvider<AttachmentAccessService> access;
    private final FileUploadService uploads;
    private final FileMetadataMapper metadata;
    private final ReadableObjectStorageClient storage;
    private final Clock clock;

    public FileStorageServiceImpl(FileUploadService uploads, FileMetadataMapper metadata,
                                  ReadableObjectStorageClient storage, Clock clock,
                                  ObjectProvider<AttachmentAccessService> access) {
        this.access = access;
        this.uploads = uploads;
        this.metadata = metadata;
        this.storage = storage;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.NEVER)
    public FileInfo upload(MultipartFile file, Actor actor) {
        return uploads.upload(file, actor);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void bind(long fileId, long orderId, Actor actor) {
        long owner = requireUser(actor);
        if (fileId <= 0 || orderId <= 0) throw new BusinessException(400, "文件或工单编号无效");
        FileMetadata row = metadata.lockById(fileId);
        if (row == null) throw new BusinessException(404, "文件不存在");
        if (row.getOwnerId() != owner) throw new BusinessException(403, "只能绑定本人上传的文件");
        if ("BOUND".equals(row.getBindingState())) {
            if (!Long.valueOf(orderId).equals(row.getBoundOrderId())) {
                throw new BusinessException(409, "文件已绑定其他工单");
            }
            requireObject(row);
            return;
        }
        if (!"UNBOUND".equals(row.getBindingState()) || row.getBoundOrderId() != null) {
            throw new BusinessException(409, "文件状态异常");
        }
        requireObject(row);
        // Evaluate expiry after waiting for the row lock and checking the private object.
        Instant now = clock.instant();
        if (!row.getExpiresAt().isAfter(now)) throw new BusinessException(410, "未绑定文件已过期");
        if (metadata.bindIfLive(fileId, owner, orderId, now) != 1) {
            throw new BusinessException(409, "文件绑定状态已变化");
        }
    }

    private void requireObject(FileMetadata row) {
        try (var input = storage.open(row.getObjectKey())) {
            if (input.read() == -1) throw new BusinessException(503, "文件内容不可用");
        } catch (IOException e) {
            throw new BusinessException(503, "文件存储暂不可用");
        }
    }

    @Override
    public String accessUrl(long fileId, Actor actor) {
        authorizedFile(fileId, actor);
        return "/api/files/" + fileId + "/content";
    }

    @Override
    public Content read(long fileId, Actor actor) {
        FileMetadata row = authorizedFile(fileId, actor);
        try (var input = storage.open(row.getObjectKey())) {
            byte[] bytes = input.readNBytes(Math.toIntExact(row.getSize()));
            if (bytes.length == 0 || bytes.length != row.getSize() || input.read() != -1) {
                throw new BusinessException(503, "文件内容异常");
            }
            return new Content(row.getMediaType(), bytes);
        } catch (IOException e) {
            throw new BusinessException(503, "文件存储暂不可用");
        }
    }

    private FileMetadata authorizedFile(long fileId, Actor actor) {
        requireUser(actor);
        FileMetadata row = metadata.findById(fileId);
        if (row == null || !"BOUND".equals(row.getBindingState()) || row.getBoundOrderId() == null) {
            throw new BusinessException(404, "附件不存在或不可见");
        }
        Boolean allowed;
        try {
            AttachmentAccessService service = access.getIfAvailable();
            allowed = service == null ? null : service.canAccess(fileId, actor);
        } catch (RuntimeException unavailable) {
            throw new BusinessException(503, "附件授权服务暂不可用");
        }
        if (allowed == null) throw new BusinessException(503, "附件授权服务暂不可用");
        if (!allowed) throw new BusinessException(403, "无权访问附件");
        return row;
    }

    private static long requireUser(Actor actor) {
        if (actor == null || actor.system() || actor.userId() == null || actor.userId() <= 0) {
            throw new BusinessException(401, "需要有效用户身份");
        }
        return actor.userId();
    }
}
