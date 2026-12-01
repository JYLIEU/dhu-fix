package com.dhu.fix.common.result;

import java.util.List;

/**
 * 分页结果：page 从 1 开始，size 默认 20、最大 100。
 */
public record PageResult<T>(List<T> records, long total, long page, long size) {

    public static <T> PageResult<T> of(List<T> records, long total, long page, long size) {
        return new PageResult<>(records, total, page, size);
    }
}
