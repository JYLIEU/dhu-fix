package com.dhu.fix.modules.files;

import com.dhu.fix.modules.files.storage.MinioObjectStorageClient;
import io.minio.MinioClient;
import okhttp3.*;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/** 真实 SDK 配合测试专属 HTTP 拦截替身，不建立网络连接或访问实际 MinIO。 */
class MinioObjectStorageClientTest {
    private MinioObjectStorageClient storage;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile boolean publicPolicy;
    private volatile boolean policyDenied;
    private volatile boolean missingBucket;
    private volatile boolean missingObject;
    private volatile boolean objectDenied;
    private volatile boolean signedRead;

    @BeforeEach void open() {
        OkHttpClient http = new OkHttpClient.Builder().addInterceptor(chain -> {
            Request request = chain.request();
            String method = request.method();
            String query = request.url().encodedQuery();
            requests.add(method + " " + request.url().encodedPath() + "?" + query);
            String body = "";
            int status = 200;
            if (method.equals("HEAD")) {
                status = missingBucket ? 404 : 200;
            } else if (method.equals("GET") && query != null && query.startsWith("location")) {
                body = "<LocationConstraint xmlns=\"http://s3.amazonaws.com/doc/2006-03-01/\"></LocationConstraint>";
            } else if (method.equals("GET") && query != null && query.startsWith("policy")) {
                if (policyDenied) {
                    status = 403;
                    body = "<Error><Code>AccessDenied</Code><Message>denied</Message><BucketName>private-files</BucketName><RequestId>test</RequestId></Error>";
                } else if (publicPolicy) {
                    body = "{\"Statement\":[{\"Effect\":\"Allow\",\"Principal\":\"*\",\"Action\":\"s3:GetObject\",\"Resource\":\"arn:aws:s3:::private-files/*\"}]}";
                } else {
                    status = 404;
                    body = "<Error><Code>NoSuchBucketPolicy</Code><Message>absent</Message><BucketName>private-files</BucketName><RequestId>test</RequestId></Error>";
                }
            } else if (method.equals("DELETE")) {
                status = 204;
            } else if (method.equals("GET")) {
                signedRead=request.header("Authorization")!=null;
                if (objectDenied) {
                    status=403;
                    body="<Error><Code>AccessDenied</Code><Message>private-internal-detail</Message><RequestId>test</RequestId></Error>";
                } else if (missingObject) {
                    status = 404;
                    body = "<Error><Code>NoSuchKey</Code><Message>private-internal-detail</Message><RequestId>test</RequestId></Error>";
                } else {
                    body = "test-private-content";
                }
            }
            return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(status).message("test response")
                    .header("Content-Type", "application/xml")
                    .header("ETag", "\"d41d8cd98f00b204e9800998ecf8427e\"")
                    .body(ResponseBody.create(MediaType.parse("application/xml"), body)).build();
        }).build();
        MinioClient client = MinioClient.builder().endpoint("http://storage.test.invalid")
                .region("us-east-1").httpClient(http)
                .credentials("test-only-access", "test-only-secret").build();
        client.setTimeout(2000, 2000, 2000);
        storage = new MinioObjectStorageClient(client, "private-files");
    }

    @Test void checksPrivateBucketThenUsesSdkPutAndDeleteOnly() {
        assertDoesNotThrow(storage::verifyPrivateBucket);
        assertDoesNotThrow(() -> storage.put("uploads/test.png", new byte[]{1, 2, 3}, "image/png"));
        assertDoesNotThrow(() -> storage.delete("uploads/test.png"));
        assertTrue(requests.stream().anyMatch(value -> value.startsWith("PUT /private-files/uploads/test.png")));
        assertTrue(requests.stream().anyMatch(value -> value.startsWith("DELETE /private-files/uploads/test.png")));
        assertFalse(requests.stream().anyMatch(value -> value.startsWith("PUT /private-files?")));
        assertFalse(requests.stream().anyMatch(value -> value.startsWith("PUT ") && value.contains("?policy")));
    }

    @Test void refusesPublicPolicyBeforeUploading() {
        publicPolicy = true;
        assertThrows(IllegalStateException.class, () -> storage.put("uploads/test.png", new byte[]{1}, "image/png"));
        assertFalse(requests.stream().anyMatch(value -> value.startsWith("PUT ")));
    }

    @Test void refusesUnavailablePolicyVerification() {
        policyDenied = true;
        assertThrows(IllegalStateException.class, storage::verifyPrivateBucket);
        assertFalse(requests.stream().anyMatch(value -> value.startsWith("PUT ")));
    }

    @Test void refusesMissingBucketWithoutCreatingIt() {
        missingBucket = true;
        assertThrows(IllegalStateException.class, storage::verifyPrivateBucket);
        assertFalse(requests.stream().anyMatch(value -> value.startsWith("PUT ")));
    }
    @Test void readsPrivateObjectAsClosableStreamUsingSignedSdkRequest() throws Exception {
        try (var input = storage.open("uploads/test.png")) {
            assertEquals("test-private-content", new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        }
        assertTrue(requests.stream().anyMatch(value -> value.startsWith("GET /private-files/uploads/test.png")));
        assertTrue(signedRead);
    }
    @Test void publicPolicyPreventsReadingBeforeObjectGet() {
        publicPolicy = true;
        assertThrows(IllegalStateException.class, () -> storage.open("uploads/test.png"));
        assertFalse(requests.stream().anyMatch(value -> value.startsWith("GET /private-files/uploads/")));
    }
    @Test void missingObjectUsesSafe404WithoutSdkDetails() {
        missingObject = true;
        var failure = assertThrows(com.dhu.fix.common.exception.BusinessException.class, () -> storage.open("uploads/missing.png"));
        assertEquals(404, failure.getCode());
        assertEquals("文件不存在", failure.getMessage());
    }
    @Test void storagePermissionFailureIsSafe503NotAUserAuthorizationDecision() {
        objectDenied=true;
        var failure=assertThrows(com.dhu.fix.common.exception.BusinessException.class,()->storage.open("uploads/test.png"));
        assertEquals(503,failure.getCode());assertEquals("文件存储暂不可用",failure.getMessage());
    }
}
