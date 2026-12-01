package com.dhu.fix.modules.analytics.util;

/**
 * CSV 公式注入防护工具类（P2）：对以 = + - @ \t \r 开头的值增加单引号前缀，并做 RFC 4180 双引号转义。
 */
public final class CsvFormulaSanitizer {

    private CsvFormulaSanitizer() {
    }

    public static String escapeCell(String raw) {
        if (raw == null) {
            return "";
        }
        String sanitized = raw;
        if (!sanitized.isEmpty()) {
            char first = sanitized.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                sanitized = "'" + sanitized;
            }
        }
        String quoted = sanitized.replace("\"", "\"\"");
        return "\"" + quoted + "\"";
    }
}
