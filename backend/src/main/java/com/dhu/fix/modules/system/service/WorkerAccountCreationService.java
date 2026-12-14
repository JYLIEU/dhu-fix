package com.dhu.fix.modules.system.service;

import com.dhu.fix.modules.audit.annotation.OperationLog;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.dto.RegisterRequest;
import com.dhu.fix.modules.system.entity.SysUser;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 系统管理员创建维修人员账号。
 * 这里只创建 sys_user 和 WORKER 角色关联，不创建 worker_profile。
 * 维修人员档案仍由既有 WorkerProfileCreationService 独立创建。
 */
@Service
public class WorkerAccountCreationService {

    private final SysUserMapper users;
    private final PasswordEncoder passwordEncoder;

    public WorkerAccountCreationService(SysUserMapper users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    @OperationLog(action = "WORKER_ACCOUNT_CREATE", targetType = "SYS_USER")
    public long create(RegisterRequest request, Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);

        if (request == null) {
            throw new BusinessException(400, "维修人员账号参数不能为空");
        }

        if (users.findByUsername(request.username()) != null) {
            throw new BusinessException(409, "用户名已存在");
        }

        SysUser user = new SysUser();
        user.setUsername(request.username());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName());
        user.setStatus("ENABLED");
        user.setAuthVersion(0L);

        // 预查询用于友好提示；数据库唯一约束仍是并发场景下的最终保障。
        try {
            int inserted = users.insert(user);
            if (inserted != 1 || user.getId() == null) {
                throw new IllegalStateException("维修人员账号未成功持久化");
            }
        } catch (DuplicateKeyException duplicate) {
            throw new BusinessException(409, "用户名已存在");
        }

        // 角色由服务端固定授予，不接受客户端传入角色。
        // WORKER 角色未初始化时抛出异常，使上面的账号插入一并回滚。
        int roleInserted = users.insertRoleByCode(user.getId(), RoleCodes.WORKER);
        if (roleInserted != 1) {
            throw new BusinessException(500, "WORKER角色未初始化，无法创建维修人员账号");
        }

        // 仅返回用户 ID，不返回明文密码、密码哈希或 Token。
        return user.getId();
    }
}
