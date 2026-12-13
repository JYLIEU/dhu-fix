package com.dhu.fix.modules.workorder.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 工单阶段 SLA 快照：每个阶段一条，进入时写入 deadline/规则版本，离开时回填结束时间。
 * 只追加与关闭，不覆盖历史，供 M4 回算历史阶段达标率。
 */
@TableName("order_phase_sla")
public class OrderPhaseSla {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Integer repairRound;
    private String phase;
    private Instant phaseStartedAt;
    private Instant phaseEndedAt;
    private Instant deadline;
    private Long ruleVersion;
    private Instant createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Integer getRepairRound() {
        return repairRound;
    }

    public void setRepairRound(Integer repairRound) {
        this.repairRound = repairRound;
    }

    public String getPhase() {
        return phase;
    }

    public void setPhase(String phase) {
        this.phase = phase;
    }

    public Instant getPhaseStartedAt() {
        return phaseStartedAt;
    }

    public void setPhaseStartedAt(Instant phaseStartedAt) {
        this.phaseStartedAt = phaseStartedAt;
    }

    public Instant getPhaseEndedAt() {
        return phaseEndedAt;
    }

    public void setPhaseEndedAt(Instant phaseEndedAt) {
        this.phaseEndedAt = phaseEndedAt;
    }

    public Instant getDeadline() {
        return deadline;
    }

    public void setDeadline(Instant deadline) {
        this.deadline = deadline;
    }

    public Long getRuleVersion() {
        return ruleVersion;
    }

    public void setRuleVersion(Long ruleVersion) {
        this.ruleVersion = ruleVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
