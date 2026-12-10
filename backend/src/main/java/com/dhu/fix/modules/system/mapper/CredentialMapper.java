package com.dhu.fix.modules.system.mapper;

import com.dhu.fix.modules.system.entity.SysUser;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface CredentialMapper {
    List<Long> lockWorkerProfiles(@Param("userId") long userId);
    SysUser lockUser(@Param("userId") long userId);
    int changePassword(@Param("userId") long userId,@Param("version") long version,@Param("hash") String hash);
}
