package com.dhu.fix.modules.workorder.spi;

import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * M1 位置解析能力接入前的临时适配器：不推断校区，统一返回 empty，工单 campusId 保持 null。
 *
 * <p>M1 提供权威 CampusResolverPort 实现（含校区层级遍历）后加 @Primary 覆盖本 Bean。
 * 在此之前，校区隔离维度的数据范围保持现状（管理员全量），不绕过权限。</p>
 */
@Component
public class CampusLocationResolverAdapter implements CampusResolverPort {

    @Override
    public Optional<Long> resolveCampusId(long locationId) {
        return Optional.empty();
    }
}
