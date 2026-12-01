package com.dhu.fix.modules.inventory.vo;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 领用单聚合视图，resultMap + collection 映射多条明细。
 */
public class MaterialRequestView {

    private Long id;
    private Long repairRecordId;
    private Long orderId;
    private Integer repairRound;
    private Long requesterId;
    private String status;
    private Long approverId;
    private Instant approvedAt;
    private Instant issuedAt;
    private Instant createdAt;
    private List<MaterialRequestDetailView> details = new ArrayList<>();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getRepairRecordId() {
        return repairRecordId;
    }

    public void setRepairRecordId(Long repairRecordId) {
        this.repairRecordId = repairRecordId;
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

    public Long getRequesterId() {
        return requesterId;
    }

    public void setRequesterId(Long requesterId) {
        this.requesterId = requesterId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getApproverId() {
        return approverId;
    }

    public void setApproverId(Long approverId) {
        this.approverId = approverId;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public void setApprovedAt(Instant approvedAt) {
        this.approvedAt = approvedAt;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public void setIssuedAt(Instant issuedAt) {
        this.issuedAt = issuedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public List<MaterialRequestDetailView> getDetails() {
        return details;
    }

    public void setDetails(List<MaterialRequestDetailView> details) {
        this.details = details;
    }
}
