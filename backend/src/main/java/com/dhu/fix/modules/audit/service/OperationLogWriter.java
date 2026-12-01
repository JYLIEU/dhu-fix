package com.dhu.fix.modules.audit.service;

import com.dhu.fix.modules.audit.entity.OperationLogEntity;
import com.dhu.fix.modules.audit.mapper.OperationLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 独立审计持久化 Bean：通过独立代理触发 REQUIRES_NEW，确保业务回滚时 ROLLED_BACK 审计仍能持久化。
 */
@Service
public class OperationLogWriter {

    private static final Logger log = LoggerFactory.getLogger(OperationLogWriter.class);
    private final OperationLogMapper operationLogMapper;

    public OperationLogWriter(OperationLogMapper operationLogMapper) {
        this.operationLogMapper = operationLogMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void saveIndependently(OperationLogEntity entry) {
        try {
            operationLogMapper.insert(entry);
        } catch (Exception ex) {
            log.error("Failed to persist operation_log, action={}, traceId={}",
                    entry.getAction(), entry.getTraceId(), ex);
        }
    }
}
