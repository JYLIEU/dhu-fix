package com.dhu.fix.modules.system.service;

import com.dhu.fix.modules.audit.annotation.OperationLog;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.system.dto.CatalogModels.*;
import com.dhu.fix.modules.system.mapper.CatalogMapper;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.sql.SQLException;
import java.time.Clock;
import java.util.*;
import java.util.function.Supplier;

/** M1 管理写入口：所有创建/改名共用完整范围锁；不保护绕过该协议的外部写入。 */
@Service
public class DictionaryWriteService {
    private static final Logger log=LoggerFactory.getLogger(DictionaryWriteService.class);
    private final CatalogMapper mapper;
    private final Clock clock;
    private final TransactionTemplate transaction;
    public DictionaryWriteService(CatalogMapper mapper,Clock clock,PlatformTransactionManager manager) {
        this.mapper=mapper;this.clock=clock;
        transaction=new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_SERIALIZABLE);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setTimeout(15);
    }
    private String name(String raw) {
        if(raw==null) throw new BusinessException(400,"名称不能为空");
        String value=raw.strip();
        if(value.isEmpty() || value.codePointCount(0,value.length())>64) throw new BusinessException(400,"名称须为1至64个字符");
        return value;
    }
    private void type(String type) {
        if(!"locations".equals(type) && !"fault-types".equals(type)) throw new BusinessException(400,"字典类型不合法");
    }
    private Item find(String type,long id) {
        var result=mapper.items(type,id,null,null,null,0,1);
        if(result.isEmpty()) throw new BusinessException(404,"字典项或父节点不存在");
        return result.get(0);
    }
    private void unique(String type,String name,Long parentId,Long id) {
        if(mapper.countName(type,name,parentId,id)>0) throw new BusinessException(409,"同一范围内已有该名称（包含停用项）");
    }
    private Item write(String type,Supplier<Item> operation) {
        // 每次重试都必须包含锁、校验及写入；禁止提交后才导致调用方外层事务失败。
        if(TransactionSynchronizationManager.isActualTransactionActive()) throw new BusinessException(409,"字典创建改名须作为独立管理操作调用");
        for(int attempt=1;attempt<=5;attempt++) {
            try {return transaction.execute(status->{mapper.lockDictionary(type);return operation.get();});}
            catch(DataAccessException failure) {
                if(deadlock(failure) && attempt<5) {log.warn("DICTIONARY_DEADLOCK_RETRY attempt={}",attempt);continue;}
                if(failure instanceof ConcurrencyFailureException || deadlock(failure)) throw new BusinessException(409,"字典写入冲突，请重试");
                throw failure;
            }
        }
        throw new BusinessException(409,"字典写入冲突，请重试");
    }
    private boolean deadlock(Throwable failure) {
        for(Throwable current=failure;current!=null;current=current.getCause())
            if(current instanceof SQLException sql && sql.getErrorCode()==1213 && "40001".equals(sql.getSQLState())) return true;
        return false;
    }
    @OperationLog(action = "DICTIONARY_CREATE", targetType = "DICTIONARY")
    public Item create(String type,DictionaryCreate request,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);type(type);String value=name(request.name());
        return write(type,()->{
            if(type.equals("locations")) {
                Integer level=request.level();Long parent=request.parentId();
                if(level==null || level<1 || level>3 || (level==1 && parent!=null) || (level>1 && (parent==null || parent<=0))) throw new BusinessException(400,"位置层级或父节点不合法");
                if(level>1) {
                    Item p=find(type,parent);
                    if(!"ENABLED".equals(p.status())) throw new BusinessException(400,"所属校区或楼栋已停用");
                    if(p.level()!=level-1) throw new BusinessException(400,"父子层级不匹配，末级地点不能创建下级");
                    if(level==2 && p.parentId()!=null) throw new BusinessException(400,"校区父级不合法");
                    if(level==3) {
                        if(p.parentId()==null) throw new BusinessException(400,"楼栋缺少校区");
                        Item root=find(type,p.parentId());
                        if(!"ENABLED".equals(root.status())) throw new BusinessException(400,"所属校区已停用");
                        if(root.level()!=1 || root.parentId()!=null) throw new BusinessException(400,"位置祖先层级不合法");
                    }
                }
            } else if(request.parentId()!=null || request.level()!=null) throw new BusinessException(400,"故障类别不接受位置层级参数");
            unique(type,value,request.parentId(),null);
            Map<String,Object> row=new HashMap<>();row.put("type",type);row.put("name",value);row.put("parentId",request.parentId());row.put("level",request.level());row.put("now",clock.instant());
            if(mapper.insertItem(row)!=1 || !(row.get("id") instanceof Number)) throw new IllegalStateException("字典创建未成功持久化");
            return find(type,((Number)row.get("id")).longValue());
        });
    }
    @OperationLog(action = "DICTIONARY_RENAME", targetType = "DICTIONARY", targetIdSpel = "#id")
    public Item rename(String type,long id,DictionaryRename request,Actor actor) {
        DictionaryCatalogService.requireAdmin(actor);type(type);String value=name(request.name());
        if(id<=0) throw new BusinessException(400,"字典ID不合法");
        return write(type,()->{
            Item item=find(type,id);unique(type,value,item.parentId(),id);
            if(!value.equals(item.name()) && mapper.renameItem(type,id,value,clock.instant())!=1) throw new BusinessException(409,"字典改名冲突");
            return find(type,id);
        });
    }
}
