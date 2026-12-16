package com.dhu.fix.modules.system.mapper;

import com.dhu.fix.modules.system.entity.SysUser;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface CredentialMapper {
    List<Long> lockWorkerProfiles(@Param("userId") long userId);
    SysUser lockUser(@Param("userId") long userId);
    int changePassword(@Param("userId") long userId,@Param("version") long version,@Param("hash") String hash);

    @Select("SELECT id FROM repair_order WHERE reporter_id=#{id} AND status NOT IN ('COMPLETED','REJECTED','CANCELLED') LIMIT 1 FOR UPDATE")
    Long unfinishedOrder(@Param("id") long id);

    @Update("UPDATE sys_user SET status='CANCELLED', auth_version=auth_version+1, updated_at=UTC_TIMESTAMP(3) " +
            "WHERE id=#{id} AND status='ENABLED' AND auth_version=#{version}")
    int cancel(@Param("id") long id, @Param("version") long version);
}
