package com.dhu.fix.modules.evaluation.vo;

import java.time.Instant;

/**
 * 工单质量上下文附件只读视图：仅消费 M1/M2 授权读取接口结果，绝不绕过鉴权或暴露私有路径。
 */
public record QualityAttachmentVO(
        long id,
        long orderId,
        long fileId,
        int repairRound,
        String type,
        Instant createdAt,
        String accessUrl,
        String accessStatus,
        String errorMessage
) {
}
