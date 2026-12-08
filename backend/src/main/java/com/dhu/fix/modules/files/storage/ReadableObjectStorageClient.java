package com.dhu.fix.modules.files.storage;

import java.io.InputStream;

/** 存储层能力，不是授权入口；仅限完成资源授权后的调用方使用并关闭流。 */
public interface ReadableObjectStorageClient extends ObjectStorageClient {
    InputStream open(String objectKey);
}
