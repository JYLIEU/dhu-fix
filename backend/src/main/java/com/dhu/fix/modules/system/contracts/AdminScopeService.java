package com.dhu.fix.modules.system.contracts;

import java.util.List;

/** Explicit campus grants only. Global access is a separate trusted SYS_ADMIN decision. */
public interface AdminScopeService {
    List<Long> listCampusIds(long userId);
    List<Long> listAdminUserIdsByCampus(long campusId);
}
