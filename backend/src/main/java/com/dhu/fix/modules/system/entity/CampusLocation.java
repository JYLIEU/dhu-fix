package com.dhu.fix.modules.system.entity;

import java.math.BigDecimal;

public record CampusLocation(Long id, Long parentId, int level, String name,
                             BigDecimal xMeter, BigDecimal yMeter, String status) {
}
