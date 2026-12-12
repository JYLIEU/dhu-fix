package com.dhu.fix.modules.workorder.service;

/**
 * 历史空校区工单回填结果。
 *
 * @param totalNull  本次扫描到的 campus_id 为空且有 location_id 的工单总数
 * @param resolved   成功解析并回填校区的工单数
 * @param unresolved 无法解析校区（location 缺失或层级异常）的工单数，保留 campus_id = NULL
 */
public record CampusBackfillResult(int totalNull, int resolved, int unresolved) {
}
