package com.dhu.fix.modules.system.mapper;

import com.dhu.fix.modules.system.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface SysUserMapper {
    SysUser findById(@Param("id") long id);
    SysUser findByUsername(@Param("username") String username);
    int insert(SysUser user);
    int insertReporterRole(@Param("userId") long userId);
    int countAdmins();
    int insertRoleByCode(@Param("userId") long userId, @Param("roleCode") String roleCode);
    int incrementAuthVersion(@Param("id") long id);
    List<String> findRoleCodes(@Param("userId") long userId);
}
