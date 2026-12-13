package com.dhu.fix.modules.system.mapper;

import com.dhu.fix.modules.system.dto.CampusGrant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AdminScopeMapper {
    List<Long> listCampusIds(@Param("userId") long userId);
    List<Long> listAdminUserIdsByCampus(@Param("campusId") long campusId);
    List<CampusGrant> listGrants(@Param("userId") Long userId, @Param("campusId") Long campusId);
    String lockAccount(@Param("userId") long userId);
    Long lockLogisticsRole(@Param("userId") long userId);
    Long lockRoot(@Param("campusId") long campusId);
    Long lockGrant(@Param("userId") long userId, @Param("campusId") long campusId);
    int insertGrant(CampusGrant grant);
    int revoke(@Param("userId") long userId, @Param("campusId") long campusId);
}
