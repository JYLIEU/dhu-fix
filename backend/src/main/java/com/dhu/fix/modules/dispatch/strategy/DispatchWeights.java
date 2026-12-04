package com.dhu.fix.modules.dispatch.strategy;

/**
 * 加权评分权重。初始配置来自总体方案 6.2，属于待实验验证的初始值而非实测最优值。
 */
public record DispatchWeights(
        double distance,
        double load,
        double skill,
        double quality
) {

    /** 普通工单：0.30D + 0.40L + 0.20K + 0.10Q。 */
    public static final DispatchWeights NORMAL = new DispatchWeights(0.30, 0.40, 0.20, 0.10);

    /** 紧急/特急：0.60D + 0.20L + 0.15K + 0.05Q，提升距离权重但不跳过技能约束。 */
    public static final DispatchWeights URGENT = new DispatchWeights(0.60, 0.20, 0.15, 0.05);

    public static DispatchWeights forPriority(String priority) {
        if (priority == null) {
            return NORMAL;
        }
        String normalized = priority.trim().toUpperCase();
        return "HIGH".equals(normalized) || "URGENT".equals(normalized) ? URGENT : NORMAL;
    }
}
