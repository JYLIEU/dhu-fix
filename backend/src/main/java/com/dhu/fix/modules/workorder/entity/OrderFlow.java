package com.dhu.fix.modules.workorder.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 工单流转记录，Append-Only。id 单调递增，同时作为 M4 通知补扫游标。
 */
@TableName("order_flow")
public class OrderFlow {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Long version;
    private Integer repairRound;
    private String action;
    private String fromStatus;
    private String toStatus;
    private Long campusId;
    private Long actorUserId;
    private Long oldWorkerId;
    private Long newWorkerId;
    private String reason;
    private Instant occurredAt;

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

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public Integer getRepairRound() {
        return repairRound;
    }

    public void setRepairRound(Integer repairRound) {
        this.repairRound = repairRound;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getFromStatus() {
        return fromStatus;
    }

    public void setFromStatus(String fromStatus) {
        this.fromStatus = fromStatus;
    }

    public String getToStatus() {
        return toStatus;
    }

    public void setToStatus(String toStatus) {
        this.toStatus = toStatus;
    }

    public Long getCampusId() {
        return campusId;
    }

    public void setCampusId(Long campusId) {
        this.campusId = campusId;
    }

    public Long getActorUserId() {
        return actorUserId;
    }

    public void setActorUserId(Long actorUserId) {
        this.actorUserId = actorUserId;
    }

    public Long getOldWorkerId() {
        return oldWorkerId;
    }

    public void setOldWorkerId(Long oldWorkerId) {
        this.oldWorkerId = oldWorkerId;
    }

    public Long getNewWorkerId() {
        return newWorkerId;
    }

    public void setNewWorkerId(Long newWorkerId) {
        this.newWorkerId = newWorkerId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }
}
