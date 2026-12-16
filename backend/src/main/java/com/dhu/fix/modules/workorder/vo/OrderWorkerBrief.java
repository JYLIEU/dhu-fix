package com.dhu.fix.modules.workorder.vo;

/**
 * 工单视图内嵌的维修人员简要信息，通过 MyBatis association 从 worker_profile 映射，
 * 避免列表页为每个工单再发一次人员查询。
 */
public class OrderWorkerBrief {

    private Long id;
    private Long userId;
    private String displayName;
    private Integer capacity;
    private Integer activeCount;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public Integer getActiveCount() {
        return activeCount;
    }

    public void setActiveCount(Integer activeCount) {
        this.activeCount = activeCount;
    }
}
