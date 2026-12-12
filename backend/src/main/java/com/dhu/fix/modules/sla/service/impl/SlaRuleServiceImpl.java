package com.dhu.fix.modules.sla.service.impl;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.sla.contracts.SlaRuleService;
import com.dhu.fix.modules.sla.dto.SlaRuleUpdateRequest;
import com.dhu.fix.modules.sla.entity.SlaRule;
import com.dhu.fix.modules.sla.mapper.SlaRuleMapper;
import com.dhu.fix.modules.sla.vo.SlaRuleVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class SlaRuleServiceImpl implements SlaRuleService {

    private final SlaRuleMapper slaRuleMapper;
    private final Clock clock;

    public SlaRuleServiceImpl(SlaRuleMapper slaRuleMapper, Clock clock) {
        this.slaRuleMapper = slaRuleMapper;
        this.clock = clock;
    }

    @Override
    public SlaDeadline resolve(String priority, String phase, Instant start) {
        if (priority == null || priority.isBlank()) {
            throw new IllegalArgumentException("SLA 优先级不能为空");
        }
        if (phase == null || phase.isBlank()) {
            throw new IllegalArgumentException("SLA 阶段不能为空");
        }
        if (!"ACCEPT".equals(phase) && !"REPAIR".equals(phase)) {
            throw new IllegalArgumentException("不支持的 SLA 阶段：" + phase);
        }
        if (start == null) {
            throw new IllegalArgumentException("SLA 阶段开始时间不能为空");
        }
        SlaRule rule = slaRuleMapper.selectLatestEnabledByPriority(priority);
        if (rule == null) {
            throw new IllegalStateException("未找到启用的 SLA 规则，priority=" + priority);
        }
        int minutes = "ACCEPT".equals(phase) ? rule.getAcceptMinutes() : rule.getRepairMinutes();
        return new SlaDeadline(start.plus(minutes, ChronoUnit.MINUTES), rule.getVersion());
    }

    public List<SlaRuleVO> listRules(String priority, Boolean enabledOnly, Actor actor) {
        RoleGuard.requireAdmin(actor);
        return slaRuleMapper.selectList(priority, enabledOnly)
                .stream()
                .map(SlaRuleVO::from)
                .toList();
    }

    @OperationLog(action = "SLA_RULE_PUBLISH", targetType = "SLA_RULE", targetIdSpel = "#req.priority()")
    @Transactional(rollbackFor = Exception.class)
    public SlaRuleVO publishNewVersion(SlaRuleUpdateRequest req, Actor actor) {
        if (!RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            throw new BusinessException(403, "仅系统管理员可修改全局 SLA 规则");
        }
        Instant now = clock.instant();
        Integer maxVersion = slaRuleMapper.selectMaxVersionForUpdate(req.priority());
        int nextVersion = (maxVersion == null ? 0 : maxVersion) + 1;

        slaRuleMapper.disableAllByPriority(req.priority(), now);

        SlaRule next = new SlaRule();
        next.setPriority(req.priority());
        next.setVersion(nextVersion);
        next.setAcceptMinutes(req.acceptMinutes());
        next.setRepairMinutes(req.repairMinutes());
        next.setEnabled(true);
        next.setCreatedAt(now);
        next.setUpdatedAt(now);
        try {
            slaRuleMapper.insert(next);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(409, "SLA 规则版本并发冲突，请刷新重试");
        }
        return SlaRuleVO.from(next);
    }
}
