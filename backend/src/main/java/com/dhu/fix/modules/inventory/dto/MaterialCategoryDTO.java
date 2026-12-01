package com.dhu.fix.modules.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建或重命名物料分类。
 */
public record MaterialCategoryDTO(
        @NotBlank @Size(max = 64) String name,
        Integer status
) {
}
