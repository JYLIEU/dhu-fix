package com.dhu.fix.modules.system.service;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.system.dto.RegisterRequest;
import com.dhu.fix.modules.system.entity.SysUser;
import com.dhu.fix.modules.system.mapper.AdminScopeMapper;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import com.dhu.fix.modules.system.mapper.AccountManagementMapper;

@Service
public class AccountManagementService {
    private final AccountManagementMapper accounts;
    private final SysUserMapper users;
    private final AdminScopeMapper scopes;
    private final AdminScopeManagementService grants;
    private final PasswordEncoder encoder;

    public AccountManagementService(SysUserMapper users, AdminScopeMapper scopes,
                                    AdminScopeManagementService grants, PasswordEncoder encoder, AccountManagementMapper accounts) {
        this.accounts = accounts;
        this.users = users;
        this.scopes = scopes;
        this.grants = grants;
        this.encoder = encoder;
    }

    public record Account(long id, String username, String displayName, String status,
                          List<String> roles, List<Long> campusIds) {}

    @Transactional(readOnly=true)
    public List<Account> list(Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        return accounts.accounts().stream().map(u -> new Account(u.getId(), u.getUsername(), u.getDisplayName(),
                u.getStatus(), users.findRoleCodes(u.getId()), scopes.listCampusIds(u.getId()))).toList();
    }

    @Transactional
    @OperationLog(action="ACCOUNT_CREATE", targetType="SYS_USER")
    public long create(RegisterRequest input, String role, Set<Long> campuses, Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if (!RoleCodes.LOGISTICS_ADMIN.equals(role) || campuses.isEmpty())
            throw new BusinessException(400,"请选择后勤管理员及负责校区");
        SysUser user = new SysUser();
        user.setUsername(input.username().strip());
        user.setDisplayName(input.displayName().strip());
        user.setPasswordHash(encoder.encode(input.password()));
        user.setStatus("ENABLED");
        user.setAuthVersion(0L);
        try {
            if (users.insert(user) != 1 || user.getId() == null) throw new IllegalStateException();
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(409,"登录账号已存在");
        }
        assign(user.getId(), campuses, actor);
        return user.getId();
    }

    private void assign(long id, Set<Long> campuses, Actor actor) {
        if (users.insertRoleByCode(id, RoleCodes.LOGISTICS_ADMIN) != 1)
            throw new BusinessException(409,"后勤管理员角色未初始化");
        for (long campus : new TreeSet<>(campuses)) grants.grant(id,campus,actor);
    }

    @Transactional
    @OperationLog(action="ACCOUNT_SCOPE_UPDATE", targetType="SYS_USER", targetIdSpel="#id")
    public void update(long id, boolean logistics, Set<Long> campuses, Actor actor) {
        checkTarget(id,actor);
        if (!logistics && !campuses.isEmpty()) throw new BusinessException(400,"撤销角色时不能保留校区");
        boolean current = scopes.lockLogisticsRole(id) != null;
        for (var grant : scopes.listGrants(id,null)) {
            if (!campuses.contains(grant.campusId())) grants.revoke(id,grant.campusId(),actor);
        }
        if (logistics && !current) {
            if (campuses.isEmpty()) throw new BusinessException(400,"请选择负责校区");
            assign(id,campuses,actor);
        } else if (logistics) {
            for (long campus : new TreeSet<>(campuses)) grants.grant(id,campus,actor);
        } else if (current) {
            if (accounts.removeLogistics(id) != 1) throw new IllegalStateException();
        }
        if (current != logistics && users.incrementAuthVersion(id) != 1) throw new IllegalStateException();
    }

    private void checkTarget(long id, Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if (!"ENABLED".equals(scopes.lockAccount(id))) throw new BusinessException(409,"账号不存在或已停用");
        if (users.findRoleCodes(id).contains(RoleCodes.SYS_ADMIN)) throw new BusinessException(403,"系统管理员账号受保护");
    }

    @Transactional
    @OperationLog(action="ACCOUNT_DISABLE", targetType="SYS_USER", targetIdSpel="#id")
    public void disable(long id, Actor actor) {
        checkTarget(id,actor);
        if (scopes.lockLogisticsRole(id) == null) throw new BusinessException(409,"仅可停用后勤管理员账号");
        if (accounts.disableAccount(id) != 1) throw new IllegalStateException();
    }
}
