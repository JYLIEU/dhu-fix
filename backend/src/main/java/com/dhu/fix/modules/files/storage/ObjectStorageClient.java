package com.dhu.fix.modules.files.storage;

/** 04A 仅提供写入和补偿删除，不暴露公开读取或签名 URL 能力。 */
public interface ObjectStorageClient {
    void put(String objectKey, byte[] content, String mediaType);

    void delete(String objectKey);
}
