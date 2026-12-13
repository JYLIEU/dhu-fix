package com.dhu.fix.modules.workorder.spi;

import java.util.Set;

/**
 * 管理员校区范围端口（对应 M4 C2）。对接 M1 {@code AdminScopeService}。
 *
 * <p>失败关闭：授权查询异常或无授权时返回空集合 / false，不做全局放行。</p>
 */
public interface AdminCampusScopePort {

    /** SYS_ADMIN 不调用本端口；LOGISTICS_ADMIN 返回其有效授权校区。 */
    Set<Long> listAuthorizedCampusIds(long adminUserId);

    /** campusId 为空或不在授权范围时返回 false。 */
    boolean hasCampusAccess(long adminUserId, Long campusId);
}
