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
    private final WorkerProfileCreationService profiles;

    public AccountManagementService(SysUserMapper users, AdminScopeMapper scopes,
                                    AdminScopeManagementService grants, PasswordEncoder encoder, AccountManagementMapper accounts,
                                    WorkerProfileCreationService profiles) {
        this.profiles = profiles;
        this.accounts = accounts;
        this.users = users;
        this.scopes = scopes;
        this.grants = grants;
        this.encoder = encoder;
    }

    public record Account(long id, String username, String displayName, String status,
                          List<String> roles, List<Long> campusIds, boolean hasProfile) {}

    @Transactional(readOnly=true)
    public List<Account> list(Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        return accounts.accounts().stream().map(u -> new Account(u.getId(), u.getUsername(), u.getDisplayName(),
                u.getStatus(), users.findRoleCodes(u.getId()), scopes.listCampusIds(u.getId()), accounts.profile(u.getId()) != null)).toList();
    }

    @Transactional
    @OperationLog(action="ACCOUNT_CREATE", summarySpel="'account creation'", targetType="SYS_USER")
    public long create(RegisterRequest input, String role, Set<Long> campuses,
                       Integer capacity, Long baseLocationId, Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if (role == null || !Set.of(RoleCodes.REPORTER, RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN).contains(role))
            throw new BusinessException(400,"不支持的账号身份");
        boolean worker = RoleCodes.WORKER.equals(role);
        if (campuses == null || RoleCodes.LOGISTICS_ADMIN.equals(role) == campuses.isEmpty())
            throw new BusinessException(400,"仅后勤管理员需要选择负责校区");
        if (worker ? capacity == null || capacity < 0 || (baseLocationId != null && baseLocationId <= 0)
                   : capacity != null || baseLocationId != null)
            throw new BusinessException(400,"维修人员档案参数不正确");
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
        if (RoleCodes.LOGISTICS_ADMIN.equals(role)) {
            assign(user.getId(), campuses, actor);
        } else {
            if (users.insertRoleByCode(user.getId(), role) != 1)
                throw new BusinessException(409,"账号角色未初始化");
            if (worker) profiles.attachNewAccount(new com.dhu.fix.modules.system.dto.WorkerProfileCreate(
                    user.getId(), capacity, baseLocationId), actor);
        }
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
        syncScopes(id, logistics, campuses, actor);
    }

    @Transactional
    @OperationLog(action="ACCOUNT_ROLES_UPDATE", targetType="SYS_USER", targetIdSpel="#id")
    public void updateRoles(long id, Set<String> roles, Set<Long> campuses, Set<String> previousRoles,
                            Set<Long> previousCampuses, Integer capacity, Long baseLocationId, Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if (!Set.of(RoleCodes.REPORTER, RoleCodes.WORKER, RoleCodes.LOGISTICS_ADMIN).containsAll(roles))
            throw new BusinessException(400,"仅可选择业务角色");
        // 与派单和账号生命周期操作保持档案先于账号的加锁顺序。
        Long profile = accounts.lockProfile(id);
        checkTarget(id,actor);
        var current = new HashSet<>(users.findRoleCodes(id));
        if (!current.equals(previousRoles) || !new HashSet<>(scopes.listCampusIds(id)).equals(previousCampuses))
            throw new BusinessException(409,"角色或校区已变化，请刷新后重试");
        boolean create = roles.contains(RoleCodes.WORKER) && profile == null;
        if (create && (capacity == null || capacity < 0))
            throw new BusinessException(400,"请填写维修人员接单容量");
        if (!create && (capacity != null || baseLocationId != null))
            throw new BusinessException(400,"仅新建维修档案时可填写档案信息");
        if (current.contains(RoleCodes.WORKER) && !roles.contains(RoleCodes.WORKER) && profile != null) {
            if (accounts.unfinished(profile) != null)
                throw new BusinessException(409,"仍有未完成维修任务，无法撤销维修人员身份");
            accounts.offDuty(profile);
        }
        for (String role : List.of(RoleCodes.REPORTER, RoleCodes.WORKER)) {
            if (roles.contains(role) == current.contains(role)) continue;
            int changed = roles.contains(role) ? users.insertRoleByCode(id,role) : accounts.removeRole(id,role);
            if (changed != 1) throw new BusinessException(409,"角色未初始化或已变化");
        }
        if (create) profiles.attachNewAccount(new com.dhu.fix.modules.system.dto.WorkerProfileCreate(
                id, capacity, baseLocationId), actor);
        boolean logistics = roles.contains(RoleCodes.LOGISTICS_ADMIN);
        // 列表仅返回有效校区。未编辑校区时不删除暂时停用的授权。
        if (logistics == current.contains(RoleCodes.LOGISTICS_ADMIN) && campuses.equals(previousCampuses)) {
            if (logistics && campuses.isEmpty()) throw new BusinessException(400,"请选择负责校区");
            for (long campus : new TreeSet<>(campuses))
                if (scopes.lockRoot(campus) == null) throw new BusinessException(400,"校区已停用");
        } else {
            syncScopes(id, logistics, campuses, actor);
        }
        if (logistics == current.contains(RoleCodes.LOGISTICS_ADMIN) && !current.equals(roles)
                && users.incrementAuthVersion(id) != 1) throw new IllegalStateException();
    }

    private void syncScopes(long id, boolean logistics, Set<Long> campuses, Actor actor) {
        if (logistics && campuses.isEmpty()) throw new BusinessException(400,"请选择负责校区");
        if (!logistics && !campuses.isEmpty()) throw new BusinessException(400,"撤销角色时不能保留校区");
        boolean current = scopes.lockLogisticsRole(id) != null;
        for (var grant : scopes.listGrants(id,null)) {
            if (!campuses.contains(grant.campusId())) grants.revoke(id,grant.campusId(),actor);
        }
        if (logistics && !current) {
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
        if (accounts.disableAccount(id) != 1) throw new IllegalStateException();
    }

    @Transactional
    @OperationLog(action="ACCOUNT_ENABLE", targetType="SYS_USER", targetIdSpel="#id")
    public void enable(long id, Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if (!"DISABLED".equals(scopes.lockAccount(id)))
            throw new BusinessException(409,"仅可启用已停用账号");
        if (users.findRoleCodes(id).contains(RoleCodes.SYS_ADMIN))
            throw new BusinessException(403,"系统管理员账号受保护");
        if (accounts.enableAccount(id) != 1) throw new BusinessException(409,"账号状态已变化");
    }
}
