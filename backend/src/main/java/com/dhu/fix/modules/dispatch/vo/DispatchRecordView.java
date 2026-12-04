package com.dhu.fix.modules.dispatch.vo;

import java.time.Instant;

/**
 * 派单评分明细视图：用于工单详情页展示每次派单的策略、候选规模与逐人得分。
 */
public class DispatchRecordView {

    private Long id;
    private Long orderId;
    private String dispatchMode;
    private String strategy;
    private String weightsVersion;
    private Integer candidateCount;
    private Long workerId;
    private String scoreDetail;
    private String outcome;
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

    public String getDispatchMode() {
        return dispatchMode;
    }

    public void setDispatchMode(String dispatchMode) {
        this.dispatchMode = dispatchMode;
    }

    public String getStrategy() {
        return strategy;
    }

    public void setStrategy(String strategy) {
        this.strategy = strategy;
    }

    public String getWeightsVersion() {
        return weightsVersion;
    }

    public void setWeightsVersion(String weightsVersion) {
        this.weightsVersion = weightsVersion;
    }

    public Integer getCandidateCount() {
        return candidateCount;
    }

    public void setCandidateCount(Integer candidateCount) {
        this.candidateCount = candidateCount;
    }

    public Long getWorkerId() {
        return workerId;
    }

    public void setWorkerId(Long workerId) {
        this.workerId = workerId;
    }

    public String getScoreDetail() {
        return scoreDetail;
    }

    public void setScoreDetail(String scoreDetail) {
        this.scoreDetail = scoreDetail;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
