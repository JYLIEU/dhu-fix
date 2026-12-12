package com.dhu.fix.modules.dispatch.service;

import com.dhu.fix.modules.dispatch.contracts.DispatchResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * 派单事务边界。
 *
 * <p>所有派单写操作（自动、人工、抢单、转派、超时重派）都在同一个显式事务里完成：
 * 工单状态推进、流转记录、派单记录、人员容量扣减必须同时成功或同时回滚。</p>
 *
 * <p>本类刻意与锁分离：{@code OrderLockService} 负责在事务之外获取/释放分布式锁，
 * 事务只包裹数据库写入，避免出现「锁已释放但事务尚未提交」的窗口期。</p>
 */
@Service
public class DispatchTransactionService {

    private final TransactionTemplate transactionTemplate;

    public DispatchTransactionService(TransactionTemplate transactionTemplate) {
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * 在派单事务中执行写操作，异常时整体回滚。
     */
    public DispatchResult execute(Supplier<DispatchResult> action) {
        return transactionTemplate.execute(status -> action.get());
    }
}
