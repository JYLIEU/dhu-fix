package com.dhu.fix.modules.dispatch.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 调度策略配置。策略与权重可切换并留痕版本，默认使用 WEIGHTED。
 */
@TableName("dispatch_config")
public class DispatchConfig {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String strategy;
    private BigDecimal weightDistance;
    private BigDecimal weightLoad;
    private BigDecimal weightSkill;
    private BigDecimal weightQuality;
    private BigDecimal urgentWeightDistance;
    private BigDecimal urgentWeightLoad;
    private BigDecimal urgentWeightSkill;
    private BigDecimal urgentWeightQuality;
    private Long version;
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getStrategy() {
        return strategy;
    }

    public void setStrategy(String strategy) {
        this.strategy = strategy;
    }

    public BigDecimal getWeightDistance() {
        return weightDistance;
    }

    public void setWeightDistance(BigDecimal weightDistance) {
        this.weightDistance = weightDistance;
    }

    public BigDecimal getWeightLoad() {
        return weightLoad;
    }

    public void setWeightLoad(BigDecimal weightLoad) {
        this.weightLoad = weightLoad;
    }

    public BigDecimal getWeightSkill() {
        return weightSkill;
    }

    public void setWeightSkill(BigDecimal weightSkill) {
        this.weightSkill = weightSkill;
    }

    public BigDecimal getWeightQuality() {
        return weightQuality;
    }

    public void setWeightQuality(BigDecimal weightQuality) {
        this.weightQuality = weightQuality;
    }

    public BigDecimal getUrgentWeightDistance() {
        return urgentWeightDistance;
    }

    public void setUrgentWeightDistance(BigDecimal urgentWeightDistance) {
        this.urgentWeightDistance = urgentWeightDistance;
    }

    public BigDecimal getUrgentWeightLoad() {
        return urgentWeightLoad;
    }

    public void setUrgentWeightLoad(BigDecimal urgentWeightLoad) {
        this.urgentWeightLoad = urgentWeightLoad;
    }

    public BigDecimal getUrgentWeightSkill() {
        return urgentWeightSkill;
    }

    public void setUrgentWeightSkill(BigDecimal urgentWeightSkill) {
        this.urgentWeightSkill = urgentWeightSkill;
    }

    public BigDecimal getUrgentWeightQuality() {
        return urgentWeightQuality;
    }

    public void setUrgentWeightQuality(BigDecimal urgentWeightQuality) {
        this.urgentWeightQuality = urgentWeightQuality;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
