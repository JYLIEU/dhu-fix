package com.dhu.fix.modules.workorder.dto;

import java.util.List;

/**
 * 工单多条件查询参数。数据范围（本人 / 本人任务 / 管理范围）由服务层按角色注入，
 * 不信任客户端传入的 reporterId / workerId。
 */
public class OrderQuery {

    private Long reporterId;
    private Long workerId;
    private String status;
    private Long categoryId;
    private String priority;
    private String keyword;
    /** 管理员授权校区范围；为空表示无授权，不得回退为全量。 */
    private List<Long> campusIds;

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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    public List<Long> getCampusIds() {
        return campusIds;
    }

    public void setCampusIds(List<Long> campusIds) {
        this.campusIds = campusIds;
    }
}
