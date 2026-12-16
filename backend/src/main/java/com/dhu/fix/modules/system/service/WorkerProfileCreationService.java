package com.dhu.fix.modules.system.service;

import com.dhu.fix.modules.audit.annotation.OperationLog;

import com.dhu.fix.common.contract.*;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.dto.CatalogModels.*;
import com.dhu.fix.modules.system.dto.WorkerProfileCreate;
import com.dhu.fix.modules.system.mapper.CatalogMapper;
import org.springframework.dao.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.*;
import java.time.Clock;
import java.sql.SQLException;
import java.util.HashMap;

@Service
public class WorkerProfileCreationService {
    private final CatalogMapper mapper;
    private final Clock clock;
    private final TransactionTemplate transaction;
    public WorkerProfileCreationService(CatalogMapper mapper,Clock clock,PlatformTransactionManager manager) {
        this.mapper=mapper;this.clock=clock;transaction=new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);transaction.setTimeout(15);
    }
    public com.dhu.fix.common.result.PageResult<WorkerAccount> accounts(String keyword,int page,int size,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);int offset=DictionaryCatalogService.offset(page,size);
        return com.dhu.fix.common.result.PageResult.of(mapper.workerAccounts(keyword,offset,size,RoleCodes.WORKER),mapper.countWorkerAccounts(keyword,RoleCodes.WORKER),page,size);
    }
    @OperationLog(action = "WORKER_PROFILE_CREATE", targetType = "SYS_USER", targetIdSpel = "#request.userId()")
    public long create(WorkerProfileCreate request,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        if(request==null || request.userId()==null || request.userId()<=0 || request.capacity()==null || request.capacity()<0
                || (request.baseLocationId()!=null && request.baseLocationId()<=0)) throw new BusinessException(400,"人员档案参数不合法");
        if(TransactionSynchronizationManager.isActualTransactionActive()) throw new BusinessException(409,"档案创建必须作为独立管理操作调用");
        for(int attempt=0;attempt<5;attempt++) {
            try {return transaction.execute(s->createLocked(request));}
            catch(DuplicateKeyException duplicate) {
                // 仅确认同账号关联已存在时认定为409，其他唯一键故障继续抛出。
                if(profileExists(request.userId())) throw new BusinessException(409,"该账号已有维修人员档案");
                throw duplicate;
            } catch(DataAccessException failure) {
                if(deadlock(failure)) {
                    if(attempt<4) continue;
                    throw new BusinessException(409,"人员档案创建并发冲突，请重试");
                }
                throw failure;
            }
        }
        throw new BusinessException(409,"人员档案创建冲突");
    }
    private boolean profileExists(long userId) {
        return Boolean.TRUE.equals(transaction.execute(s->mapper.currentProfileByUser(userId)!=null));
    }
    private long createLocked(WorkerProfileCreate request) {
        // INSERT取得新档案行锁；账号校验前不提交，失败完整回滚。
        // 避免空索引间隙锁升级，也不引入账号→已有档案的反向锁顺序。
        var row=new HashMap<String,Object>();row.put("userId",request.userId());row.put("capacity",request.capacity());
        row.put("baseLocationId",request.baseLocationId());row.put("now",clock.instant());
        if(mapper.insertProfile(row)!=1 || !(row.get("id") instanceof Number id)) throw new IllegalStateException("人员档案未成功持久化");
        var account=mapper.lockWorkerAccount(request.userId());
        if(account==null) throw new BusinessException(404,"系统账号不存在");
        if(!"ENABLED".equals(account.status()) || mapper.lockWorkerRole(request.userId(),RoleCodes.WORKER)==null)
            throw new BusinessException(400,"必须选择启用且具有WORKER角色的账号");
        if(request.baseLocationId()!=null && mapper.lockValidBaseLocation(request.baseLocationId())==null)
            throw new BusinessException(400,"基准位置必须是启用校区下的有效二级楼栋");
        return id.longValue();
    }
    private boolean deadlock(Throwable error) {
        for(Throwable cause=error;cause!=null;cause=cause.getCause())
            if(cause instanceof SQLException sql && (sql.getErrorCode()==1213 || "40001".equals(sql.getSQLState()))) return true;
        return false;
    }

    // 由账号管理事务调用，角色与档案一起提交或回滚。
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long attachNewAccount(WorkerProfileCreate request, Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);
        return createLocked(request);
    }
}
