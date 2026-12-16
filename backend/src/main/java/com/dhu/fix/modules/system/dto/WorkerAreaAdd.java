package com.dhu.fix.modules.system.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 人员ID来自路由，服务区域与基准位置互不联动。 */
public record WorkerAreaAdd(@NotNull @Positive Long locationId,
                            java.util.Set<@NotNull @Positive Long> confirmedLocationIds) {}
