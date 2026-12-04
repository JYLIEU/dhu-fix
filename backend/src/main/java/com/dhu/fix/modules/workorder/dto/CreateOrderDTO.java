package com.dhu.fix.modules.workorder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 在线报修请求。requestKey 由客户端生成，与 (reporter_id, request_key) 唯一索引共同保证幂等。
 */
public class CreateOrderDTO {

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

    /** 已由 M1 上传完成的文件ID，创建工单时一并在同一事务内绑定。 */
    private List<Long> fileIds;

    @Size(max = 64, message = "幂等键不能超过 64 字符")
    private String requestKey;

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

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }
}
