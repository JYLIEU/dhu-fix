package com.dhu.fix.modules.audit.util;

import com.dhu.fix.modules.audit.annotation.AuditSummaryProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 白名单优先 + 黑名单兜底脱敏摘要器：
 * 1) AuditSummaryProvider 输出显式白名单字段；
 * 2) 未知复杂对象仅记录简单类名，防止隐私字段泄密；
 * 3) 对结果字符串再次进行正则黑名单脱敏（URL签名/JWT/密钥/Cookie/邮箱/手机/身份证）。
 */
@Component
public class SensitiveDataMasker {

    private static final Pattern PRESIGNED_URL_PATTERN = Pattern.compile(
            "(?i)https?://[^\\s\"']+\\?(?:[^\\s\"']*(?:X-Amz-|signature=|token=|expires=)[^\\s\"']*)"
    );
    private static final Pattern PRIVATE_FILE_PATH_PATTERN = Pattern.compile(
            "(?i)(?:[A-Za-z]:\\\\[^\\s\"']*?|[./\\\\]*)?var[/\\\\]private-files[/\\\\][^\\s\"']+"
    );
    private static final Pattern BEARER_JWT_PATTERN = Pattern.compile(
            "(?i)Bearer\\s+[A-Za-z0-9-_]+\\.[A-Za-z0-9-_]+\\.[A-Za-z0-9-_]+"
    );
    private static final Pattern BARE_JWT_PATTERN = Pattern.compile(
            "\\beyJ[A-Za-z0-9_-]{4,}\\.[A-Za-z0-9_-]{4,}\\.[A-Za-z0-9_-]{4,}\\b"
    );
    private static final Pattern JSON_QUOTED_SECRET_PATTERN = Pattern.compile(
            "(?i)(\"(?:password|passwd|pwd|secret|token|authorization|refreshToken|accessToken|cookie|apiKey|phone|mobile|idCard)\"\\s*:\\s*\")([^\"]*)(\")"
    );
    private static final Pattern KV_SECRET_PATTERN = Pattern.compile(
            "(?i)(password|passwd|pwd|secret|token|authorization|refreshToken|accessToken|cookie|apiKey|X-Amz-Signature)\\s*[=:]\\s*(?:Bearer\\s+)?([^,;\\s\\]}\"]+)"
    );
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "(?i)([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})"
    );
    private static final Pattern CN_MOBILE_PATTERN = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern CN_IDCARD_PATTERN = Pattern.compile("(?<!\\d)([1-9]\\d{5})\\d{8}(\\d{3}[0-9Xx])(?!\\d)");

    public String summarizeArgs(Object[] args) {
        if (args == null || args.length == 0) {
            return "[]";
        }
        String raw = Arrays.stream(args)
                .map(this::allowlistedDescribe)
                .collect(Collectors.joining(", ", "[", "]"));
        return scrubFallback(raw);
    }

    public String scrubFallback(String raw) {
        if (raw == null) {
            return "";
        }
        String masked = PRESIGNED_URL_PATTERN.matcher(raw).replaceAll("[MASKED_URL]");
        masked = PRIVATE_FILE_PATH_PATTERN.matcher(masked).replaceAll("[MASKED_PATH]");
        masked = BEARER_JWT_PATTERN.matcher(masked).replaceAll("Bearer ***");
        masked = BARE_JWT_PATTERN.matcher(masked).replaceAll("[MASKED_JWT]");
        masked = JSON_QUOTED_SECRET_PATTERN.matcher(masked).replaceAll("$1***$3");
        masked = KV_SECRET_PATTERN.matcher(masked).replaceAll("$1=***");
        masked = EMAIL_PATTERN.matcher(masked).replaceAll("$1***@$2");
        masked = CN_MOBILE_PATTERN.matcher(masked).replaceAll("$1****$2");
        masked = CN_IDCARD_PATTERN.matcher(masked).replaceAll("$1********$2");
        return masked.length() > 950 ? masked.substring(0, 950) + "..." : masked;
    }

    private String allowlistedDescribe(Object arg) {
        if (arg == null) {
            return "null";
        }
        if (arg instanceof AuditSummaryProvider provider) {
            return provider.toAuditSummary();
        }
        if (arg instanceof Number || arg instanceof Boolean || arg instanceof Enum<?>
                || arg instanceof Instant || arg instanceof UUID) {
            return String.valueOf(arg);
        }
        if (arg instanceof CharSequence seq) {
            String s = seq.toString();
            return s.length() > 500 ? s.substring(0, 500) + "..." : s;
        }
        if (arg instanceof MultipartFile file) {
            return "MultipartFile(size=" + file.getSize() + ")";
        }
        if (arg instanceof byte[] bytes) {
            return "byte[" + bytes.length + "]";
        }
        return arg.getClass().getSimpleName() + "(unlisted)";
    }
}
