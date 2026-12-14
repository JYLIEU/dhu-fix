package com.dhu.fix.modules.system.service;

import com.dhu.fix.modules.audit.annotation.OperationLog;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.system.dto.CatalogModels.Item;
import com.dhu.fix.modules.system.mapper.CatalogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import com.dhu.fix.modules.system.contracts.AdminScopeService;
import java.util.*;

@Service
public class DictionaryCatalogService {
    private final CatalogMapper mapper;
    private final Clock clock;
    private final AdminScopeService scopes;
    public DictionaryCatalogService(CatalogMapper mapper, Clock clock, AdminScopeService scopes) {
        this.mapper=mapper;
        this.clock=clock;
        this.scopes=scopes;
    }

    @Transactional(readOnly=true)
    public PageResult<Item> visible(String type, Long parentId, Long id, int page, int size, Actor actor) {
        validate(type,parentId);
        int start = offset(page,size);
        if ("locations".equals(type) && RoleGuard.hasAny(actor,RoleCodes.LOGISTICS_ADMIN)
                && !RoleGuard.hasAny(actor,RoleCodes.SYS_ADMIN)) {
            List<Long> campuses = scopes.listCampusIds(actor.userId());
            if (campuses.isEmpty()) return PageResult.of(List.of(),0L,page,size);
            return PageResult.of(mapper.scopedLocations(campuses,id,parentId,start,size),
                    mapper.countScopedLocations(campuses,id,parentId),page,size);
        }
        if (id != null) return PageResult.of(List.of(item(type,id)),1L,page,size);
        return list(type,parentId,"ENABLED",null,page,size);
    }
    public static void requireAdmin(Actor actor) {
        if (!RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) throw new BusinessException(403,"仅系统管理员可维护基础目录");
    }
    public static void validateStatus(String status) {
        if (status!=null && !Set.of("ENABLED","DISABLED").contains(status)) throw new BusinessException(400,"状态不合法");
    }
    public static int offset(int page,int size) {
        if (page<1 || size<1 || size>100 || (long)(page-1)*size>Integer.MAX_VALUE) throw new BusinessException(400,"分页参数不合法");
        return (page-1)*size;
    }
    private void validate(String type,Long parentId) {
        if (type==null || !Set.of("locations","fault-types").contains(type)) throw new BusinessException(400,"字典类型不合法");
        if (parentId!=null && (parentId<=0 || !type.equals("locations"))) throw new BusinessException(400,"父节点参数不合法");
    }
    @Transactional(readOnly=true)
    public PageResult<Item> list(String type,Long parentId,String status,String keyword,int page,int size) {
        validate(type,parentId); validateStatus(status); int start=offset(page,size);
        return PageResult.of(mapper.items(type,null,parentId,status,keyword,start,size),mapper.countItems(type,null,parentId,status,keyword),page,size);
    }
    @Transactional(readOnly=true)
    public Item item(String type,long id) {
        validate(type,null); if(id<=0) throw new BusinessException(400,"字典ID不合法");
        var items=mapper.items(type,id,null,"ENABLED",null,0,1);
        if(items.isEmpty()) throw new BusinessException(404,"字典项不存在或已停用");
        return items.get(0);
    }
    @Transactional(readOnly=true)
    public Map<String,PageResult<Item>> batch(List<String> types,int page,int size,Actor actor) {
        if(types==null || types.isEmpty() || types.size()>2) throw new BusinessException(400,"字典类型数量不合法");
        for(String type:types) validate(type,null);
        Map<String,PageResult<Item>> result=new LinkedHashMap<>();
        for(String type:types) result.put(type,visible(type,null,null,page,size,actor));
        return result;
    }
    @Transactional
    @OperationLog(action = "DICTIONARY_STATUS_CHANGE", targetType = "DICTIONARY", targetIdSpel = "#id")
    public void setStatus(String type,long id,String status,Actor actor) {
        requireAdmin(actor); validate(type,null); validateStatus(status);
        if(id<=0 || status==null) throw new BusinessException(400,"字典参数不合法");
        if(mapper.setStatus(type,id,status,clock.instant())!=1) throw new BusinessException(404,"字典项不存在");
    }
}
