package com.dhu.fix.modules.system.dto;

import jakarta.validation.constraints.Positive;

/** null表示清空；档案ID仅取自路由，不接受账号或负载字段。 */
public record WorkerBaseLocationChange(@Positive Long baseLocationId) {}
