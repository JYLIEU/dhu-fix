package com.dhu.fix.modules.dispatch.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 调度策略配置请求。策略可切换，权重留痕版本由服务端递增。
 */
public class DispatchStrategyDTO {

    @NotBlank(message = "派单策略不能为空")
    private String strategy;

    public String getStrategy() {
        return strategy;
    }

    public void setStrategy(String strategy) {
        this.strategy = strategy;
    }
}
