package com.dhu.fix.modules.dispatch.spi;

import java.util.OptionalInt;

/**
 * M2 依赖 M4 的历史质量分端口。无有效评价时返回空，由调度侧采用中性默认 80 分。
 */
public interface QualityScorePort {

    OptionalInt workerQuality(long workerId);
}
