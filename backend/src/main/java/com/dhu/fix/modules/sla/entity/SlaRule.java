package com.dhu.fix.modules.sla.entity;

import java.time.Instant;

public class SlaRule {
    private Long id;
    private String priority;
    private Integer version;
    private Integer acceptMinutes;
    private Integer repairMinutes;
    private Boolean enabled;
    private Instant createdAt;
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }

    public Integer getAcceptMinutes() {
        return acceptMinutes;
    }

    public void setAcceptMinutes(Integer acceptMinutes) {
        this.acceptMinutes = acceptMinutes;
    }

    public Integer getRepairMinutes() {
        return repairMinutes;
    }

    public void setRepairMinutes(Integer repairMinutes) {
        this.repairMinutes = repairMinutes;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
