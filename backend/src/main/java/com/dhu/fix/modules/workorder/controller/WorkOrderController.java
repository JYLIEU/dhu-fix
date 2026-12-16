package com.dhu.fix.modules.workorder.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.OrderAction;
import com.dhu.fix.common.contract.OrderSnapshot;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.contract.RoleGuard;
import com.dhu.fix.common.contract.TransitionCommand;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.workorder.contracts.WorkOrderQueryService;
import com.dhu.fix.modules.workorder.contracts.WorkOrderService;
import com.dhu.fix.modules.workorder.dto.CreateOrderDTO;
import com.dhu.fix.modules.workorder.dto.OrderActionDTO;
import com.dhu.fix.modules.workorder.dto.UpdateOrderDTO;
import com.dhu.fix.modules.workorder.dto.OrderQuery;
import com.dhu.fix.modules.workorder.dto.ReviewOrderDTO;
import com.dhu.fix.modules.workorder.service.CampusBackfillResult;
import com.dhu.fix.modules.workorder.service.CampusBackfillService;
import com.dhu.fix.modules.workorder.service.WorkOrderCommandService;
import com.dhu.fix.modules.workorder.vo.OrderAttachmentView;
import com.dhu.fix.modules.workorder.vo.OrderDuplicateView;
import com.dhu.fix.modules.workorder.vo.OrderFlowView;
import com.dhu.fix.modules.workorder.vo.OrderView;

import java.util.List;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * 报修工单接口（M2）。所有写操作要求 expectedVersion，状态写入统一走 WorkOrderService。
 */
@RestController
@RequestMapping("/api")
public class WorkOrderController {

    private final WorkOrderCommandService commandService;
    private final WorkOrderService workOrderService;
    private final WorkOrderQueryService queryService;
    private final CampusBackfillService campusBackfillService;
    private final ActorAccessor actorAccessor;

    public WorkOrderController(WorkOrderCommandService commandService,
                               WorkOrderService workOrderService,
                               WorkOrderQueryService queryService,
                               CampusBackfillService campusBackfillService,
                               ActorAccessor actorAccessor) {
        this.commandService = commandService;
        this.workOrderService = workOrderService;
        this.queryService = queryService;
        this.campusBackfillService = campusBackfillService;
        this.actorAccessor = actorAccessor;
    }

    @PostMapping("/orders")
    public ApiResponse<OrderSnapshot> create(@Valid @RequestBody CreateOrderDTO dto) {
        return ApiResponse.success(commandService.create(dto, actorAccessor.requireActor()));
    }

    @GetMapping("/orders")
    public ApiResponse<PageResult<OrderView>> list(@ModelAttribute OrderQuery query,
                                                   @RequestParam(required = false) Integer page,
                                                   @RequestParam(required = false) Integer size) {
        return ApiResponse.success(queryService.listOrders(query, page, size, actorAccessor.requireActor()));
    }

    @GetMapping("/orders/duplicates")
    public ApiResponse<List<OrderDuplicateView>> duplicates(@RequestParam String title,
                                                             @RequestParam long categoryId,
                                                             @RequestParam long locationId) {
        return ApiResponse.success(queryService.findDuplicates(title, categoryId, locationId,
                actorAccessor.requireActor()));
    }

    @GetMapping("/orders/{id}")
    public ApiResponse<OrderView> detail(@PathVariable long id) {
        return ApiResponse.success(queryService.getDetail(id, actorAccessor.requireActor()));
    }

    /**
     * 报修人补充编辑被退回（NEED_INFO）工单的内容，不改状态。
     * 编辑保存后仍处 NEED_INFO，重新提交审核需另行调用 resubmit。
     */
    @PutMapping("/orders/{id}")
    public ApiResponse<OrderSnapshot> update(@PathVariable long id,
                                             @Valid @RequestBody UpdateOrderDTO dto) {
        return ApiResponse.success(commandService.updateOrder(id, dto, actorAccessor.requireActor()));
    }

    @GetMapping("/orders/{id}/flows")
    public ApiResponse<PageResult<OrderFlowView>> flows(@PathVariable long id,
                                                        @RequestParam(required = false) Integer page,
                                                        @RequestParam(required = false) Integer size) {
        return ApiResponse.success(queryService.listFlows(id, page, size, actorAccessor.requireActor()));
    }

    /**
     * 工单附件列表。只返回业务关联元数据，文件内容由 M1 私有读取接口按同一授权实时校验。
     */
    @GetMapping("/orders/{id}/attachments")
    public ApiResponse<List<OrderAttachmentView>> attachments(@PathVariable long id) {
        return ApiResponse.success(queryService.listAttachments(id, actorAccessor.requireActor()));
    }

    @PostMapping("/orders/{id}/review")
    public ApiResponse<OrderSnapshot> review(@PathVariable long id,
                                             @Valid @RequestBody ReviewOrderDTO dto) {
        OrderAction action = switch (dto.getDecision().trim().toUpperCase()) {
            case "APPROVE" -> OrderAction.REVIEW_APPROVE;
            case "REJECT" -> OrderAction.REVIEW_REJECT;
            case "REQUEST_INFO" -> OrderAction.REQUEST_INFO;
            default -> throw new BusinessException(400, "审核结论必须为 APPROVE / REJECT / REQUEST_INFO");
        };
        Actor actor = actorAccessor.requireActor();
        return ApiResponse.success(workOrderService.transition(
                new TransitionCommand(id, dto.getExpectedVersion(), action, null, dto.getReason()), actor));
    }

    @PostMapping("/orders/{id}/resubmit")
    public ApiResponse<OrderSnapshot> resubmit(@PathVariable long id,
                                               @Valid @RequestBody OrderActionDTO dto) {
        return ApiResponse.success(submit(id, OrderAction.RESUBMIT, dto));
    }

    @PostMapping("/orders/{id}/cancel")
    public ApiResponse<OrderSnapshot> cancel(@PathVariable long id,
                                             @Valid @RequestBody OrderActionDTO dto) {
        return ApiResponse.success(submit(id, OrderAction.CANCEL, dto));
    }

    /**
     * 历史空校区工单回填（仅 SYS_ADMIN）。
     * 幂等执行，仅补齐 campus_id 为空的工单与流转记录，不覆盖已有归属。
     */
    @PostMapping("/admin/orders/campus-backfill")
    public ApiResponse<CampusBackfillResult> backfillCampus() {
        Actor actor = actorAccessor.requireActor();
        if (!RoleGuard.hasAny(actor, RoleCodes.SYS_ADMIN)) {
            throw new BusinessException(403, "仅系统管理员可执行校区回填");
        }
        return ApiResponse.success(campusBackfillService.backfill());
    }

    private OrderSnapshot submit(long id, OrderAction action, OrderActionDTO dto) {
        Actor actor = actorAccessor.requireActor();
        return workOrderService.transition(
                new TransitionCommand(id, dto.getExpectedVersion(), action, null, dto.getReason()), actor);
    }
}
