package com.dhu.fix.modules.dispatch.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 批量自动派单请求。每张工单携带自己的期望版本，避免使用列表查询后的过期版本。
 */
public class BatchDispatchRequestDTO {

    @NotEmpty(message = "批量派单工单不能为空")
    @Valid
    private List<Item> items;

    public List<Item> getItems() {
        return items;
    }

    public void setItems(List<Item> items) {
        this.items = items;
    }

    public static class Item {

        @NotNull(message = "orderId 不能为空")
        private Long orderId;

        @NotNull(message = "expectedVersion 不能为空")
        private Long expectedVersion;

        public Long getOrderId() {
            return orderId;
        }

        public void setOrderId(Long orderId) {
            this.orderId = orderId;
        }

        public Long getExpectedVersion() {
            return expectedVersion;
        }

        public void setExpectedVersion(Long expectedVersion) {
            this.expectedVersion = expectedVersion;
        }
    }
}
