package com.dhu.fix.modules.workorder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.List;

/**
 * 报修人补充编辑被退回（NEED_INFO）工单的请求。
 * 仅允许报修人本人在工单处于 NEED_INFO 时提交，expectedVersion 保证乐观锁。
 */
public class UpdateOrderDTO {

    @NotBlank(message = "工单标题不能为空")
    @Size(max = 255, message = "工单标题不能超过 255 字符")
    private String title;

    @Size(max = 5000, message = "故障描述不能超过 5000 字符")
    private String description;

    @NotNull(message = "故障类别不能为空")
    private Long categoryId;

    @NotNull(message = "报修位置不能为空")
    private Long locationId;

    private String priority;

    /** 本次额外新增的文件ID，已在的附件不受影响（一期只增不删）。 */
    private List<Long> fileIds;

    @NotNull(message = "expectedVersion 不能为空")
    @PositiveOrZero(message = "expectedVersion 不能为负")
    private Long expectedVersion;

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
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

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public List<Long> getFileIds() {
        return fileIds;
    }

    public void setFileIds(List<Long> fileIds) {
        this.fileIds = fileIds;
    }

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }
}
