package com.dhu.fix.modules.notification.spi;

import java.util.List;
import java.util.OptionalLong;

/**
 * M4 对 M1 身份目录与校区权限范围的 SPI 端口（对应 G1-6 / G1-8）。
 */
public interface IdentityDirectoryGateway {

    OptionalLong findUserIdByWorkerId(long workerProfileId);

    List<Long> listCampusIds(long userId);

    List<Long> listAdminUserIdsByCampus(long campusId);

    /**
     * 将任意层级的地点 ID 解析为所属根校区 ID。
     * 默认在未单独实现层级解析时透传原值，正式接入 M1 后应返回根校区 ID。
     */
    default long resolveCampusIdByLocationId(long locationId) {
        return locationId;
    }
}
