package com.dhu.fix.modules.system.service;

import com.dhu.fix.modules.audit.annotation.OperationLog;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.system.dto.CatalogModels.*;
import com.dhu.fix.modules.system.dto.WorkerBaseLocationChange;
import com.dhu.fix.modules.system.mapper.CatalogMapper;
import com.dhu.fix.modules.system.mapper.WorkerProfileMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;

@Service
public class WorkerManagementService {
    private final CatalogMapper mapper;
    private final WorkerProfileMapper profiles;
    private final Clock clock;
    public WorkerManagementService(CatalogMapper mapper,WorkerProfileMapper profiles,Clock clock) { this.mapper=mapper;this.profiles=profiles;this.clock=clock; }
    @Transactional(readOnly=true)
    public PageResult<Worker> list(Long id,String keyword,String status,Boolean onDuty,Long baseLocationId,int page,int size,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor); DictionaryCatalogService.validateStatus(status);
        int offset=DictionaryCatalogService.offset(page,size);
        if((id!=null && id<=0)||(baseLocationId!=null && baseLocationId<=0)) throw new BusinessException(400,"目录ID不合法");
        return PageResult.of(mapper.workers(id,keyword,status,onDuty,baseLocationId,offset,size),mapper.countWorkers(id,keyword,status,onDuty,baseLocationId),page,size);
    }
    @Transactional
    @OperationLog(action = "WORKER_PROFILE_UPDATE", targetType = "WORKER_PROFILE", targetIdSpel = "#change.workerId()")
    public void update(WorkerChange change,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if(change.workerId()<=0 || change.capacity()==null || change.capacity()<0 || change.onDuty()==null) throw new BusinessException(400,"人员参数不合法");
        var profile=profiles.selectForUpdate(change.workerId());
        if(profile==null) throw new BusinessException(404,"维修人员档案不存在");
        if(change.capacity()<profile.activeCount()) throw new BusinessException(409,"容量不能低于当前负载");
        if(mapper.updateWorker(change.workerId(),change.onDuty(),change.capacity(),clock.instant())!=1) throw new BusinessException(409,"人员容量更新冲突");
    }
    @Transactional(readOnly=true)
    public PageResult<BaseLocation> baseLocations(String keyword,int page,int size,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        int offset=DictionaryCatalogService.offset(page,size);
        return PageResult.of(mapper.baseLocations(keyword,offset,size),mapper.countBaseLocations(keyword),page,size);
    }
    @Transactional
    @OperationLog(action = "WORKER_BASE_LOCATION_CHANGE", targetType = "WORKER_PROFILE", targetIdSpel = "#workerId")
    public void changeBaseLocation(long workerId,WorkerBaseLocationChange change,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if(workerId<=0 || change==null || (change.baseLocationId()!=null && change.baseLocationId()<=0))
            throw new BusinessException(400,"基准位置参数不合法");
        if(profiles.selectForUpdate(workerId)==null) throw new BusinessException(404,"维修人员档案不存在");
        // 锁定读取获取当前楼栋/校区状态，验证与档案更新处于同一事务。
        if(change.baseLocationId()!=null && mapper.lockValidBaseLocation(change.baseLocationId())==null)
            throw new BusinessException(400,"基准位置必须是启用校区下的有效二级楼栋");
        if(mapper.updateBaseLocation(workerId,change.baseLocationId(),clock.instant())!=1)
            throw new BusinessException(409,"基准位置更新冲突");
    }
    @Transactional(readOnly=true)
    public java.util.List<Skill> skills(long workerId,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if(workerId<=0) throw new BusinessException(400,"人员ID不合法");
        if(mapper.findWorkerId(workerId)==null) throw new BusinessException(404,"维修人员档案不存在");
        return java.util.List.copyOf(mapper.workerSkills(workerId));
    }
    private void lockSkillOwner(long workerId,long categoryId,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if(workerId<=0 || categoryId<=0) throw new BusinessException(400,"技能参数不合法");
        if(profiles.selectForUpdate(workerId)==null) throw new BusinessException(404,"维修人员档案不存在");
    }
    private void requireActiveCategory(long categoryId) {
        if(mapper.lockActiveSkillCategory(categoryId)==null) throw new BusinessException(400,"技能类别不存在或已停用");
    }
    private void validateProficiency(Integer proficiency) {
        if(proficiency==null || proficiency<0 || proficiency>100) throw new BusinessException(400,"熟练度必须为0到100的整数");
    }
    @Transactional
    @OperationLog(action = "WORKER_SKILL_ADD", targetType = "WORKER_SKILL", targetIdSpel = "#workerId")
    public void addSkill(long workerId,long categoryId,Integer proficiency,Actor actor) {
        lockSkillOwner(workerId,categoryId,actor);validateProficiency(proficiency);requireActiveCategory(categoryId);
        if(mapper.lockSkill(workerId,categoryId)!=null) throw new BusinessException(409,"维修人员已具备该技能");
        try {
            if(mapper.insertSkill(workerId,categoryId,proficiency)!=1) throw new BusinessException(409,"技能添加冲突");
        } catch(org.springframework.dao.DuplicateKeyException duplicate) {
            throw new BusinessException(409,"维修人员已具备该技能");
        }
    }
    @Transactional
    @OperationLog(action = "WORKER_SKILL_UPDATE", targetType = "WORKER_SKILL", targetIdSpel = "#workerId")
    public void changeSkill(long workerId,long categoryId,Integer proficiency,Actor actor) {
        lockSkillOwner(workerId,categoryId,actor);validateProficiency(proficiency);
        // 顺序统一为档案→类别→技能，使用当前读，避免重复读快照下漏判并发添加。
        requireActiveCategory(categoryId);
        Integer current=mapper.lockSkill(workerId,categoryId);
        if(current==null) throw new BusinessException(404,"维修人员技能不存在");
        if(!current.equals(proficiency) && mapper.changeSkill(workerId,categoryId,proficiency)!=1)
            throw new BusinessException(409,"技能更新冲突");
    }
    @Transactional
    @OperationLog(action = "WORKER_SKILL_DELETE", targetType = "WORKER_SKILL", targetIdSpel = "#workerId")
    public void deleteSkill(long workerId,long categoryId,Actor actor) {
        lockSkillOwner(workerId,categoryId,actor);
        boolean active=mapper.lockActiveSkillCategory(categoryId)!=null;
        // 缺失技能始终404；真正删除仍要求启用类别，并保持档案→类别→技能顺序。
        if(mapper.lockSkill(workerId,categoryId)==null) throw new BusinessException(404,"维修人员技能不存在");
        if(!active) throw new BusinessException(400,"技能类别不存在或已停用");
        if(mapper.deleteSkill(workerId,categoryId)!=1) throw new BusinessException(409,"技能删除冲突");
    }
    @Transactional(readOnly=true)
    public java.util.List<Area> areas(long workerId,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if(workerId<=0) throw new BusinessException(400,"人员ID不合法");
        if(mapper.findWorkerId(workerId)==null) throw new BusinessException(404,"维修人员档案不存在");
        return java.util.List.copyOf(mapper.workerAreas(workerId));
    }
    private void lockAreaOwner(long workerId,long locationId,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if(workerId<=0 || locationId<=0) throw new BusinessException(400,"服务区域参数不合法");
        if(profiles.selectForUpdate(workerId)==null) throw new BusinessException(404,"维修人员档案不存在");
    }
    @Transactional
    @OperationLog(action = "WORKER_AREA_ADD", targetType = "WORKER_AREA", targetIdSpel = "#workerId")
    public void addArea(long workerId,long locationId,Actor actor) {
        applyArea(workerId, locationId, java.util.Set.of(), actor);
    }

    public record AreaPlan(String name, java.util.List<Area> covered, boolean registered) {}

    @Transactional
    public AreaPlan previewArea(long workerId, long locationId, Actor actor) {
        lockAreaOwner(workerId, locationId, actor);
        if (mapper.lockValidAreaLocation(locationId) == null)
            throw new BusinessException(400,"该位置或上级位置已停用或设置有误，请先检查位置字典");
        var target = mapper.areaTarget(locationId);
        var related = mapper.lockRelatedAreas(workerId,locationId);
        boolean registered = false;
        var covered = new java.util.ArrayList<Area>();
        for (Area area : related) {
            if (area.locationId() == locationId) registered = true;
            else if (area.level() < target.level())
                throw new BusinessException(409,"已登记的“" + area.name() + "”包含该位置，无需重复添加");
            else covered.add(area);
        }
        if (registered && covered.isEmpty()) throw new BusinessException(409,"该服务区域已登记，无需再次添加");
        return new AreaPlan(target.name(), covered, registered);
    }

    @Transactional
    @OperationLog(action = "WORKER_AREA_ADD", targetType = "WORKER_AREA", targetIdSpel = "#workerId")
    public void adjustArea(long workerId, long locationId, java.util.Set<Long> confirmed, Actor actor) {
        applyArea(workerId,locationId,confirmed,actor);
    }

    private void applyArea(long workerId,long locationId,java.util.Set<Long> confirmed,Actor actor) {
        // 同一人员的增删都先锁档案。预览不跨请求持锁，写入必须重新计算。
        var plan = previewArea(workerId,locationId,actor);
        var ids = plan.covered().stream().map(Area::locationId).collect(java.util.stream.Collectors.toSet());
        if (!ids.equals(confirmed))
            throw new BusinessException(409,"请重新选择服务区域，核对并确认需要整理的地点");
        try {
            if (!plan.registered() && mapper.insertArea(workerId,locationId)!=1)
                throw new BusinessException(409,"添加失败，请刷新后重试");
        } catch(org.springframework.dao.DuplicateKeyException duplicate) {
            throw new BusinessException(409,"该服务区域已登记，请刷新后查看");
        }
        for (Area area : plan.covered()) {
            if (mapper.deleteArea(workerId,area.locationId()) != 1)
                throw new BusinessException(409,"服务范围已变化，请重新查询并确认");
        }
    }
    @Transactional
    @OperationLog(action = "WORKER_AREA_DELETE", targetType = "WORKER_AREA", targetIdSpel = "#workerId")
    public void deleteArea(long workerId,long locationId,Actor actor) {
        lockAreaOwner(workerId,locationId,actor);
        boolean valid=mapper.lockValidAreaLocation(locationId)!=null;
        if(mapper.lockArea(workerId,locationId)==null) throw new BusinessException(404,"服务区域关联不存在");
        if(!valid) throw new BusinessException(400,"服务区域位置不存在、已停用或层级关系不合法");
        if(mapper.deleteArea(workerId,locationId)!=1) throw new BusinessException(409,"服务区域删除冲突");
    }
}
