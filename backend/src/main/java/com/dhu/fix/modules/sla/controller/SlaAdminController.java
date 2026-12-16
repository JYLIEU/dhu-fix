package com.dhu.fix.modules.sla.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.sla.dto.SlaEventQuery;
import com.dhu.fix.modules.sla.dto.SlaRuleUpdateRequest;
import com.dhu.fix.modules.sla.service.SlaAdminService;
import com.dhu.fix.modules.sla.service.LocalSlaAcceptanceService;
import com.dhu.fix.modules.sla.task.SlaScanTask;
import com.dhu.fix.modules.sla.vo.SlaEventPageVO;
import com.dhu.fix.modules.sla.vo.SlaRuleVO;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.support.ScheduledMethodRunnable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class SlaAdminController {

    private final ActorAccessor actorAccessor;
    private final SlaAdminService slaAdminService;

    @Autowired(required = false)
    private List<ScheduledTaskHolder> scheduledTaskHolders = List.of();

    @Autowired(required = false)
    private LocalSlaAcceptanceService localAcceptance;

    public SlaAdminController(ActorAccessor actorAccessor, SlaAdminService slaAdminService) {
        this.actorAccessor = actorAccessor;
        this.slaAdminService = slaAdminService;
    }

    @GetMapping("/sla-rules")
    public ApiResponse<List<SlaRuleVO>> listRules(@RequestParam(required = false) String priority,
                                                  @RequestParam(required = false) Boolean enabledOnly) {
        return ApiResponse.success(slaAdminService.listRules(priority, enabledOnly, actorAccessor.requireActor()));
    }

    @PutMapping("/sla-rules")
    public ApiResponse<SlaRuleVO> publishRule(@Valid @RequestBody SlaRuleUpdateRequest req) {
        return ApiResponse.success(slaAdminService.publishNewVersion(req, actorAccessor.requireActor()));
    }

    @GetMapping("/sla-events")
    public ApiResponse<SlaEventPageVO> listEvents(@Valid SlaEventQuery query) {
        var actor = actorAccessor.requireActor();
        var page = slaAdminService.listEvents(query, actor);
        boolean schedulingEnabled = scheduledTaskHolders.stream()
                .flatMap(holder -> holder.getScheduledTasks().stream())
                .anyMatch(task -> task.getTask().getRunnable() instanceof ScheduledMethodRunnable method
                        && method.getTarget() instanceof SlaScanTask);
        return ApiResponse.success(SlaEventPageVO.from(page, schedulingEnabled,
                localAcceptance != null && localAcceptance.available(actor)));
    }
}
