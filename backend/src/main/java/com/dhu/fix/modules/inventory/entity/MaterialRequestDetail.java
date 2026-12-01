package com.dhu.fix.modules.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 物料领用明细。
 * consumed_qty = quantity - returned_qty；issue_unit_price 为出库时点历史单价。
 */
@TableName("material_request_detail")
public class MaterialRequestDetail {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long requestId;
    private Long materialId;
    private BigDecimal quantity;
    private BigDecimal returnedQty;
    private BigDecimal consumedQty;
    private BigDecimal issueUnitPrice;
    private Instant createdAt;
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getRequestId() {
        return requestId;
    }

    public void setRequestId(Long requestId) {
        this.requestId = requestId;
    }

    public Long getMaterialId() {
        return materialId;
    }

    public void setMaterialId(Long materialId) {
        this.materialId = materialId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public void setQuantity(BigDecimal quantity) {
        this.quantity = quantity;
    }

    public BigDecimal getReturnedQty() {
        return returnedQty;
    }

    public void setReturnedQty(BigDecimal returnedQty) {
        this.returnedQty = returnedQty;
    }

    public BigDecimal getConsumedQty() {
        return consumedQty;
    }

    public void setConsumedQty(BigDecimal consumedQty) {
        this.consumedQty = consumedQty;
    }

    public BigDecimal getIssueUnitPrice() {
        return issueUnitPrice;
    }

    public void setIssueUnitPrice(BigDecimal issueUnitPrice) {
        this.issueUnitPrice = issueUnitPrice;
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
