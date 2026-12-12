package com.dhu.fix.modules.audit;

import com.dhu.fix.modules.audit.annotation.AuditSummaryProvider;
import com.dhu.fix.modules.audit.util.SensitiveDataMasker;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveDataMaskerTest {

    private final SensitiveDataMasker masker = new SensitiveDataMasker();

    @Test
    void shouldMaskSecretsPiiJwtPresignedUrlAndIgnoreUnlistedDtoFields() {
        record UnlistedRequest(String homeAddress, String password) {}
        record SafeRequest(Long orderId, String remark) implements AuditSummaryProvider {
            @Override
            public String toAuditSummary() {
                return "orderId=" + orderId + ", remark=" + remark;
            }
        }

        String rawPayload = "{\"password\":\"123456\",\"authorization\":\"Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.sig123456\","
                + "\"cookie\":\"SESSION=abc\"} "
                + "Bearer eyJhbGciOiJIUzI1NiJ9.eyJhIjoxfQ.bearerSig99 "
                + "eyJhbGciOiJIUzI1NiJ9.eyJ1c2VyIjoiYSJ9.xyz12345678 "
                + "alice@dhu.edu.cn 13812345678 310101199901011234 "
                + "https://storage.local/bucket/a.png?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Signature=deadbeef";
        MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", "abc".getBytes(StandardCharsets.UTF_8));

        String summary = masker.summarizeArgs(new Object[]{
                new UnlistedRequest("秘密宿舍12号", "topSecret"),
                new SafeRequest(101L, "联系人13900001111"),
                rawPayload,
                file
        });

        assertThat(summary).doesNotContain("秘密宿舍");
        assertThat(summary).doesNotContain("topSecret");
        assertThat(summary).contains("UnlistedRequest(unlisted)");
        assertThat(summary).contains("orderId=101");
        assertThat(summary).contains("139****1111");
        assertThat(summary).doesNotContain("123456");
        assertThat(summary).doesNotContain("sig123456");
        assertThat(summary).doesNotContain("bearerSig99");
        assertThat(summary).doesNotContain("xyz12345678");
        assertThat(summary).doesNotContain("SESSION=abc");
        assertThat(summary).doesNotContain("alice@dhu.edu.cn");
        assertThat(summary).doesNotContain("13812345678");
        assertThat(summary).doesNotContain("310101199901011234");
        assertThat(summary).doesNotContain("deadbeef");
        assertThat(summary).contains("[MASKED_URL]");
        assertThat(summary).contains("[MASKED_JWT]");
        assertThat(summary).contains("Bearer ***");
        assertThat(summary).contains("MultipartFile(size=3)");
    }

    @Test
    void shouldMaskPrivateFilePathsAndSignedFileUrls() {
        String raw = "read var/private-files/2026/12/photo.png or D:\\secret\\var\\private-files\\a.jpg "
                + "and https://campus.example.com/api/files/12/content?signature=deadbeef123&expires=999";
        String masked = masker.scrubFallback(raw);
        assertThat(masked).doesNotContain("var/private-files/2026/12/photo.png");
        assertThat(masked).doesNotContain("var\\private-files\\a.jpg");
        assertThat(masked).doesNotContain("deadbeef123");
        assertThat(masked).contains("[MASKED_PATH]");
        assertThat(masked).contains("[MASKED_URL]");
    }
}
