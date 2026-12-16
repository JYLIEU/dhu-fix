package com.dhu.fix.modules.workorder.vo;

import java.time.Instant;

/**
 * 工单流转记录视图，用于详情页时间线与 M4 通知补扫重建。
 */
public class OrderFlowView {

    private Long id;
    private Long orderId;
    private Long version;
    private Integer repairRound;
    private String action;
    private String fromStatus;
    private String toStatus;
    private Long actorUserId;
    private String actorName;
    private Long reporterId;
    private String reporterName;
    private Long campusId;
    private Long oldWorkerId;
    private String oldWorkerName;
    private Long newWorkerId;
    private String newWorkerName;
    private Instant occurredAt;
    private String reason;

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

    public Long getActorUserId() {
        return actorUserId;
    }

    public void setActorUserId(Long actorUserId) {
        this.actorUserId = actorUserId;
    }

    public String getActorName() {
        return actorName;
    }

    public void setActorName(String actorName) {
        this.actorName = actorName;
    }

    public Long getReporterId() {
        return reporterId;
    }

    public void setReporterId(Long reporterId) {
        this.reporterId = reporterId;
    }

    public String getReporterName() {
        return reporterName;
    }

    public void setReporterName(String reporterName) {
        this.reporterName = reporterName;
    }

    public Long getCampusId() {
        return campusId;
    }

    public void setCampusId(Long campusId) {
        this.campusId = campusId;
    }

    public Long getOldWorkerId() {
        return oldWorkerId;
    }

    public void setOldWorkerId(Long oldWorkerId) {
        this.oldWorkerId = oldWorkerId;
    }

    public String getOldWorkerName() {
        return oldWorkerName;
    }

    public void setOldWorkerName(String oldWorkerName) {
        this.oldWorkerName = oldWorkerName;
    }

    public Long getNewWorkerId() {
        return newWorkerId;
    }

    public void setNewWorkerId(Long newWorkerId) {
        this.newWorkerId = newWorkerId;
    }

    public String getNewWorkerName() {
        return newWorkerName;
    }

    public void setNewWorkerName(String newWorkerName) {
        this.newWorkerName = newWorkerName;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
