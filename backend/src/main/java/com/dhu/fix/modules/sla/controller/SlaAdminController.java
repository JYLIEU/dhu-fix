package com.dhu.fix.modules.sla.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.sla.dto.SlaEventQuery;
import com.dhu.fix.modules.sla.dto.SlaRuleUpdateRequest;
import com.dhu.fix.modules.sla.service.SlaAdminService;
import com.dhu.fix.modules.sla.vo.SlaEventVO;
import com.dhu.fix.modules.sla.vo.SlaRuleVO;
import jakarta.validation.Valid;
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
    public ApiResponse<PageResult<SlaEventVO>> listEvents(SlaEventQuery query) {
        return ApiResponse.success(slaAdminService.listEvents(query, actorAccessor.requireActor()));
    }
}
