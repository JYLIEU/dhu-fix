package com.dhu.fix.modules.files.contracts;

import com.dhu.fix.common.contract.Actor;
import org.springframework.web.multipart.MultipartFile;

/** 文件模块启用时提供。绑定加入工单事务，缺少附件授权时拒绝签发 URL。 */
public interface FileStorageService {
    FileInfo upload(MultipartFile file, Actor actor);

    void bind(long fileId, long orderId, Actor actor);

    String accessUrl(long fileId, Actor actor);
}
