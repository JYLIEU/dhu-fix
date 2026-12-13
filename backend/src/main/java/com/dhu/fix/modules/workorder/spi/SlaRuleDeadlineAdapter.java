package com.dhu.fix.modules.workorder.spi;

import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.sla.contracts.SlaRuleService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * 对接 M4 SlaRuleService 的适配器。M4 未接入时返回 null，不降级为本地硬编码时限。
 */
@Component
public class SlaRuleDeadlineAdapter implements SlaDeadlinePort {

    private final ObjectProvider<SlaRuleService> slaRuleServiceProvider;

    public SlaRuleDeadlineAdapter(ObjectProvider<SlaRuleService> slaRuleServiceProvider) {
        this.slaRuleServiceProvider = slaRuleServiceProvider;
    }

    @Override
    public SlaDeadline resolveDeadline(String priority, String phase, Instant start) {
        SlaRuleService service = slaRuleServiceProvider.getIfAvailable();
        if (service == null || start == null) {
            return null;
        }
        try {
            // 完整透传 deadline + ruleVersion，供工单阶段快照留存历史规则依据
            return service.resolve(priority, phase, start);
        } catch (RuntimeException ex) {
            // SLA 规则未初始化或阶段未支持时降级为无截止时间，保证工单主流程不被运维模块阻塞。
            return null;
        }
    }
}
