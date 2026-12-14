package com.dhu.fix.modules.maintenance.vo;

import java.time.Instant;

/**
 * 维修工作台任务视图，来自 repair_order 与 repair_record 的只读投影。
 * workerId 为 worker_profile.id。
 */
public class MaintenanceTaskView {

    private Long orderId;
    private String orderNo;
    private String title;
    private String priority;
    private String status;
    private Long version;
    private Integer repairRound;
    private Long categoryId;
    private Long locationId;
    private Long campusId;
    private Long reporterId;
    private Long workerId;
    private Instant deadline;
    private Instant phaseStartedAt;
    private Long repairRecordId;
    private String progress;
    private Instant startedAt;

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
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

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public Long getLocationId() {
        return locationId;
    }

    public void setLocationId(Long locationId) {
        this.locationId = locationId;
    }

    public Long getCampusId() {
        return campusId;
    }

    public void setCampusId(Long campusId) {
        this.campusId = campusId;
    }

    public Long getReporterId() {
        return reporterId;
    }

    public void setReporterId(Long reporterId) {
        this.reporterId = reporterId;
    }

    public Long getWorkerId() {
        return workerId;
    }

    public void setWorkerId(Long workerId) {
        this.workerId = workerId;
    }

    public Instant getDeadline() {
        return deadline;
    }

    public void setDeadline(Instant deadline) {
        this.deadline = deadline;
    }

    public Instant getPhaseStartedAt() {
        return phaseStartedAt;
    }

    public void setPhaseStartedAt(Instant phaseStartedAt) {
        this.phaseStartedAt = phaseStartedAt;
    }

    public Long getRepairRecordId() {
        return repairRecordId;
    }

    public void setRepairRecordId(Long repairRecordId) {
        this.repairRecordId = repairRecordId;
    }

    public String getProgress() {
        return progress;
    }

    public void setProgress(String progress) {
        this.progress = progress;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }
}
