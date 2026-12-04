package com.dhu.fix.modules.dispatch.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 调度命令幂等记录。M4 超时重派携带稳定 commandId，重复投递直接返回首次结果。
 */
@TableName("dispatch_command")
public class DispatchCommand {

    @TableId
    private String commandId;
    private Long orderId;
    private String outcome;
    private Long resultWorkerId;
    private Long resultVersion;
    private Instant createdAt;

    public String getCommandId() {
        return commandId;
    }

    public void setCommandId(String commandId) {
        this.commandId = commandId;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public Long getResultWorkerId() {
        return resultWorkerId;
    }

    public void setResultWorkerId(Long resultWorkerId) {
        this.resultWorkerId = resultWorkerId;
    }

    public Long getResultVersion() {
        return resultVersion;
    }

    public void setResultVersion(Long resultVersion) {
        this.resultVersion = resultVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
