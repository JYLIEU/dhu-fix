package com.dhu.fix.modules.system.service;

import com.dhu.fix.modules.audit.annotation.OperationLog;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.dto.CampusGrant;
import com.dhu.fix.modules.system.mapper.AdminScopeMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Service
public class AdminScopeManagementService {
    private final AdminScopeMapper mapper;
    private final Clock clock;

    public AdminScopeManagementService(AdminScopeMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    private static void check(Actor actor, Long userId, Long campusId) {
        if (actor == null || actor.userId() == null || actor.userId() <= 0 || actor.system()) {
            throw new BusinessException(401, "需要有效用户身份");
        }
        DictionaryCatalogService.requireAdmin(actor);
        if ((userId != null && userId <= 0) || (campusId != null && campusId <= 0)) {
            throw new BusinessException(400, "账号或校区编号无效");
        }
    }

    public List<CampusGrant> list(Long userId, Long campusId, Actor actor) {
        check(actor, userId, campusId);
        return mapper.listGrants(userId, campusId);
    }

    @Transactional(rollbackFor = Exception.class)
    @OperationLog(action = "ADMIN_CAMPUS_GRANT_REQUEST", targetType = "SYS_USER_CAMPUS", targetIdSpel = "#userId")
    public void grant(long userId, long campusId, Actor actor) {
        check(actor, userId, campusId);
        // Serialize concurrent grants for this account before checking the composite key.
        String status = mapper.lockAccount(userId);
        if (status == null) throw new BusinessException(404, "目标账号不存在");
        if (!"ENABLED".equals(status) || mapper.lockLogisticsRole(userId) == null) {
            throw new BusinessException(400, "只能授权给启用的后勤管理员");
        }
        if (mapper.lockRoot(campusId) == null) throw new BusinessException(400, "校区必须是启用的根节点");
        if (mapper.lockGrant(userId, campusId) != null) return;
        if (mapper.insertGrant(new CampusGrant(userId, campusId, actor.userId(), clock.instant())) != 1) {
            throw new BusinessException(409, "校区授权写入失败");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    @OperationLog(action = "ADMIN_CAMPUS_REVOKE_REQUEST", targetType = "SYS_USER_CAMPUS", targetIdSpel = "#userId")
    public void revoke(long userId, long campusId, Actor actor) {
        check(actor, userId, campusId);
        // Also allow removal after account/role/campus deactivation. Missing grants are a no-op.
        mapper.revoke(userId, campusId);
    }
}
