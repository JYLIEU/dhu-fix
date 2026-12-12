package com.dhu.fix.common.ratelimit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 单 JVM 限流声明。参数索引按被拦截方法的参数顺序，从 0 开始。
 * keyParameterIndexes 组成限流维度；窗口秒数和最大次数从指定数值参数读取。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {
    int[] keyParameterIndexes();

    int windowSecondsParameterIndex();

    int maxCountParameterIndex();

    String message() default "请求过于频繁，请稍后重试";
}
