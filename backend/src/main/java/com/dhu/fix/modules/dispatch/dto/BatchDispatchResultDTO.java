package com.dhu.fix.modules.dispatch.dto;

/**
 * 批量派单中的单张执行结果。success=false 时 message 给出业务原因。
 */
public record BatchDispatchResultDTO(
        Long orderId,
        boolean success,
        String outcome,
        Long workerId,
        Long orderVersion,
        String message
) {
}
