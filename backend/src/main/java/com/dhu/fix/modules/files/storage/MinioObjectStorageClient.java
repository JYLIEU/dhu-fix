package com.dhu.fix.modules.files.storage;

import com.dhu.fix.common.exception.BusinessException;
import io.minio.*;
import io.minio.errors.ErrorResponseException;

import java.io.ByteArrayInputStream;

public class MinioObjectStorageClient implements ReadableObjectStorageClient {
    private final MinioClient client;
    private final String bucket;

    public MinioObjectStorageClient(MinioClient client, String bucket) {
        this.client = client;
        this.bucket = bucket;
    }

    /** 只接受无桶策略的已有私有桶，不自动创建或修改策略。 */
    public void verifyPrivateBucket() {
        try {
            if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                throw new IllegalStateException("文件存储桶不存在");
            }
            try {
                String policy = client.getBucketPolicy(GetBucketPolicyArgs.builder().bucket(bucket).build());
                if (policy != null && !policy.isBlank()) {
                    throw new IllegalStateException("文件桶必须无桶访问策略，拒绝启用文件服务");
                }
            } catch (ErrorResponseException error) {
                if (!"NoSuchBucketPolicy".equals(error.errorResponse().code())) {
                    throw error;
                }
            }
        } catch (IllegalStateException unsafe) {
            throw unsafe;
        } catch (Exception failure) {
            // 不传播 SDK 原始响应，避免凭据、签名参数或远端信息进入响应/日志。
            throw new IllegalStateException("无法验证私有文件桶，拒绝启用文件服务");
        }
    }

    @Override
    public void put(String objectKey, byte[] content, String mediaType) {
        verifyPrivateBucket();
        try (ByteArrayInputStream stream = new ByteArrayInputStream(content)) {
            client.putObject(PutObjectArgs.builder().bucket(bucket).object(objectKey)
                    .contentType(mediaType).stream(stream, content.length, -1).build());
        } catch (Exception failure) {
            throw new BusinessException(503, "文件对象上传失败");
        }
    }

    @Override
    public java.io.InputStream open(String objectKey) {
        verifyPrivateBucket();
        try {
            return client.getObject(GetObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (ErrorResponseException failure) {
            if ("NoSuchKey".equals(failure.errorResponse().code())) {
                throw new BusinessException(404, "文件不存在");
            }
            throw new BusinessException(503, "文件存储暂不可用");
        } catch (Exception failure) {
            throw new BusinessException(503, "文件存储暂不可用");
        }
    }

    @Override
    public void delete(String objectKey) {
        try {
            client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (Exception failure) {
            throw new BusinessException(503, "文件对象补偿删除失败");
        }
    }
}
