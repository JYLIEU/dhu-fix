package com.dhu.fix.modules.system.config;

import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.system.entity.SysUser;
import com.dhu.fix.modules.system.mapper.SysUserMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

@Configuration
public class InitialAdminBootstrap implements ApplicationRunner {
    private final SysUserMapper users; private final PasswordEncoder passwords;
    public InitialAdminBootstrap(SysUserMapper users, PasswordEncoder passwords) { this.users=users; this.passwords=passwords; }
    @Override @Transactional
    public void run(ApplicationArguments args) {
        if (!Boolean.parseBoolean(System.getenv().getOrDefault("INITIAL_ADMIN_ENABLED", "false"))) return;
        String username = System.getenv("INITIAL_ADMIN_USERNAME"); String password = System.getenv("INITIAL_ADMIN_PASSWORD");
        if (username == null || username.isBlank() || password == null || password.length() < 8) throw new IllegalStateException("受控管理员初始化需要环境变量");
        if (users.countAdmins() > 0 || users.findByUsername(username) != null) throw new IllegalStateException("管理员已存在，拒绝重复初始化");
        SysUser user = new SysUser(); user.setUsername(username); user.setPasswordHash(passwords.encode(password)); user.setDisplayName(username); user.setStatus("ENABLED"); user.setAuthVersion(0L); users.insert(user); users.insertRoleByCode(user.getId(), RoleCodes.SYS_ADMIN);
    }
}
