package com.dhu.fix.modules.system.mapper;

import com.dhu.fix.modules.system.entity.SysUser;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface AccountManagementMapper {
    @Select("SELECT id, username, display_name, status FROM sys_user ORDER BY id")
    List<SysUser> accounts();

    @Delete("DELETE FROM sys_user_role WHERE user_id=#{id} AND role_id IN (SELECT id FROM sys_role WHERE role_code='LOGISTICS_ADMIN')")
    int removeLogistics(@Param("id") long id);

    @Update("UPDATE sys_user SET status='DISABLED', auth_version=auth_version+1, updated_at=UTC_TIMESTAMP(3) WHERE id=#{id}")
    int disableAccount(@Param("id") long id);

}
