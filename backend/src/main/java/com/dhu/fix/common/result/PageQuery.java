package com.dhu.fix.common.result;

/**
 * 分页参数：page 从 1 开始，size 默认 20，最大 100。
 */
public record PageQuery(int page, int size) {

    public static PageQuery of(Integer page, Integer size) {
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 ? 20 : Math.min(size, 100);
        return new PageQuery(p, s);
    }

    public int offset() {
        return (page - 1) * size;
    }
}
