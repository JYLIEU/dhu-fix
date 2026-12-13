package com.dhu.fix.modules.system.service.impl;

import com.dhu.fix.modules.system.contracts.AdminScopeService;
import com.dhu.fix.modules.system.mapper.AdminScopeMapper;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AdminScopeServiceImpl implements AdminScopeService {
    private final AdminScopeMapper mapper;

    public AdminScopeServiceImpl(AdminScopeMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<Long> listCampusIds(long userId) {
        return userId <= 0 ? List.of() : List.copyOf(mapper.listCampusIds(userId));
    }

    @Override
    public List<Long> listAdminUserIdsByCampus(long campusId) {
        return campusId <= 0 ? List.of() : List.copyOf(mapper.listAdminUserIdsByCampus(campusId));
    }
}
