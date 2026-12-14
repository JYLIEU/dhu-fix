package com.dhu.fix.modules.workorder.spi;

import com.dhu.fix.modules.system.contracts.AdminScopeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

/**
 * 对接 M1 管理员校区授权关系的适配器。查询异常按失败关闭处理。
 */
@Component
public class AdminScopeCampusAdapter implements AdminCampusScopePort {

    private static final Logger log = LoggerFactory.getLogger(AdminScopeCampusAdapter.class);

    private final ObjectProvider<AdminScopeService> adminScopeServiceProvider;

    public AdminScopeCampusAdapter(ObjectProvider<AdminScopeService> adminScopeServiceProvider) {
        this.adminScopeServiceProvider = adminScopeServiceProvider;
    }

    @Override
    public Set<Long> listAuthorizedCampusIds(long adminUserId) {
        if (adminUserId <= 0) {
            return Set.of();
        }
        AdminScopeService service = adminScopeServiceProvider.getIfAvailable();
        if (service == null) {
            return Set.of();
        }
        try {
            return new HashSet<>(service.listCampusIds(adminUserId));
        } catch (RuntimeException e) {
            log.warn("管理员校区授权查询失败，按无授权处理 userId={}", adminUserId, e);
            return Set.of();
        }
    }

    @Override
    public boolean hasCampusAccess(long adminUserId, Long campusId) {
        return campusId != null && listAuthorizedCampusIds(adminUserId).contains(campusId);
    }
}
