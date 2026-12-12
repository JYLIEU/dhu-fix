package com.dhu.fix.modules.workorder.spi;

import java.util.Optional;

/**
 * M2 依赖 M1 地点目录的校区解析端口（对应 M4-06-D1）。
 *
 * <p>将任意层级的地点 ID 解析为所属根校区 ID。M1 提供权威 resolveCampusId(locationId)
 * 实现后，应以 @Primary 覆盖本端口的临时适配器，M2 业务代码无需改动。</p>
 *
 * <p>未解析到校区时返回 empty，工单 campusId 保持 null，不做推断或默认全局校区。</p>
 */
public interface CampusResolverPort {

    Optional<Long> resolveCampusId(long locationId);
}
