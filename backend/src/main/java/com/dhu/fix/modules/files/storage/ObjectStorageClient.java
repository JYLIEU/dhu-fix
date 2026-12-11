package com.dhu.fix.modules.files.storage;

/** 私有对象存储端口；不暴露公开URL，具体文件授权由上层业务服务负责。 */
public interface ObjectStorageClient {
    void put(String objectKey, byte[] content, String mediaType);

    void delete(String objectKey);
}
