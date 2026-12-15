package com.dhu.fix.modules.maintenance.enums;

/**
 * 维修记录子状态，不增加工单主状态。
 * COMPLETED 为维修完工终态：维修员提交完成后由 markFinished 一并写入，
 * 供前端区分"维修施工中"与"已完工"，不影响返修轮次与历史记录。
 */
public enum RepairProgress {
    INSPECTING,
    WAITING_MATERIAL,
    PROCESSING,
    COMPLETED
}
