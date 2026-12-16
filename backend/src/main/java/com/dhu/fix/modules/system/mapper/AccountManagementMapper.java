package com.dhu.fix.modules.system.mapper;

import com.dhu.fix.modules.system.entity.SysUser;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface AccountManagementMapper {
    @Select("SELECT id, username, display_name, status FROM sys_user ORDER BY id")
    List<SysUser> accounts();

    @Select("SELECT id FROM worker_profile WHERE user_id=#{id}")
    Long profile(long id);

    @Select("SELECT id FROM worker_profile WHERE user_id=#{id} FOR UPDATE")
    Long lockProfile(long id);

    @Select("SELECT id FROM repair_order WHERE worker_id=#{profile} AND status NOT IN ('COMPLETED','REJECTED','CANCELLED') LIMIT 1 FOR UPDATE")
    Long unfinished(long profile);

    @Update("UPDATE worker_profile SET on_duty=FALSE, updated_at=UTC_TIMESTAMP(3) WHERE id=#{profile}")
    void offDuty(long profile);

    @Delete("DELETE FROM sys_user_role WHERE user_id=#{id} AND role_id IN (SELECT id FROM sys_role WHERE role_code=#{role})")
    int removeRole(@Param("id") long id, @Param("role") String role);

    @Delete("DELETE FROM sys_user_role WHERE user_id=#{id} AND role_id IN (SELECT id FROM sys_role WHERE role_code='LOGISTICS_ADMIN')")
    int removeLogistics(@Param("id") long id);

    @Update("UPDATE sys_user SET status='DISABLED', auth_version=auth_version+1, updated_at=UTC_TIMESTAMP(3) WHERE id=#{id} AND status='ENABLED'")
    int disableAccount(@Param("id") long id);

    @Update("UPDATE sys_user SET status='ENABLED', auth_version=auth_version+1, updated_at=UTC_TIMESTAMP(3) WHERE id=#{id} AND status='DISABLED'")
    int enableAccount(@Param("id") long id);
}
