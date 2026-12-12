package com.dhu.fix.modules.files.contracts;

import com.dhu.fix.common.contract.Actor;
import org.springframework.web.multipart.MultipartFile;

/** 总体契约完整边界。04A 仅提供内部 FileUploadService，尚无此完整接口的生产 Bean。 */
public interface FileStorageService {
    FileInfo upload(MultipartFile file, Actor actor);

    void bind(long fileId, long orderId, Actor actor);

    String accessUrl(long fileId, Actor actor);
}
