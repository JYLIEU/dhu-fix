package com.dhu.fix.modules.system.service.impl;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.system.contracts.AdminScopeService;
import com.dhu.fix.modules.system.contracts.DictionaryService;
import com.dhu.fix.modules.system.contracts.WorkerDirectoryService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.OptionalLong;

@Component
public class M4IdentityDirectoryAdapter implements IdentityDirectoryGateway {
    private final WorkerDirectoryService workers;
    private final AdminScopeService scopes;
    private final DictionaryService dictionary;

    public M4IdentityDirectoryAdapter(WorkerDirectoryService workers, AdminScopeService scopes,
                                      DictionaryService dictionary) {
        this.workers = workers;
        this.scopes = scopes;
        this.dictionary = dictionary;
    }

    @Override
    public OptionalLong findUserIdByWorkerId(long workerProfileId) {
        return workers.findUserIdByWorkerId(workerProfileId);
    }

    @Override
    public List<Long> listCampusIds(long userId) {
        return scopes.listCampusIds(userId);
    }

    @Override
    public List<Long> listAdminUserIdsByCampus(long campusId) {
        return scopes.listAdminUserIdsByCampus(campusId);
    }

    @Override
    public long resolveCampusIdByLocationId(long locationId) {
        return dictionary.resolveCampusId(locationId)
                .orElseThrow(() -> new BusinessException(409, "无法确定工单所属校区"));
    }
}
