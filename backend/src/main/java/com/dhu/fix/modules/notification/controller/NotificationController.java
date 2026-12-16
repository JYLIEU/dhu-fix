package com.dhu.fix.modules.notification.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.notification.dto.NotificationBatchReadRequest;
import com.dhu.fix.modules.notification.dto.NotificationQuery;
import com.dhu.fix.modules.notification.service.NotificationQueryService;
import com.dhu.fix.modules.notification.service.UrgeService;
import com.dhu.fix.modules.notification.vo.NotificationBatchReadVO;
import com.dhu.fix.modules.notification.vo.NotificationVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class NotificationController {

    private final ActorAccessor actorAccessor;
    private final NotificationQueryService notificationQueryService;
    private final UrgeService urgeService;

    public NotificationController(ActorAccessor actorAccessor,
                                  NotificationQueryService notificationQueryService,
                                  UrgeService urgeService) {
        this.actorAccessor = actorAccessor;
        this.notificationQueryService = notificationQueryService;
        this.urgeService = urgeService;
    }

    @GetMapping("/notifications")
    public ApiResponse<PageResult<NotificationVO>> list(NotificationQuery query) {
        return ApiResponse.success(
                notificationQueryService.listMyNotifications(query, actorAccessor.requireActor()));
    }

    @GetMapping("/notifications/unread-count")
    public ApiResponse<Map<String, Long>> unreadCount() {
        long count = notificationQueryService.countMyUnread(actorAccessor.requireActor());
        return ApiResponse.success(Map.of("unreadCount", count));
    }

    @PatchMapping("/notifications/{id}/read")
    public ApiResponse<NotificationVO> markRead(@PathVariable("id") long id) {
        return ApiResponse.success(notificationQueryService.markRead(id, actorAccessor.requireActor()));
    }

    @PatchMapping("/notifications/read-batch")
    public ApiResponse<NotificationBatchReadVO> markBatchRead(
            @Valid @RequestBody NotificationBatchReadRequest request) {
        return ApiResponse.success(
                notificationQueryService.markBatchRead(request.ids(), actorAccessor.requireActor()));
    }

    @PatchMapping("/notifications/read-all")
    public ApiResponse<NotificationBatchReadVO> markAllRead() {
        return ApiResponse.success(notificationQueryService.markAllRead(actorAccessor.requireActor()));
    }

    @GetMapping("/orders/{id}/urge-availability")
    public ApiResponse<Boolean> urgeAvailability(@PathVariable("id") long orderId) {
        return ApiResponse.success(urgeService.canNotify(orderId, actorAccessor.requireActor()));
    }

    @PostMapping("/orders/{id}/urge")
    public ApiResponse<Void> urge(@PathVariable("id") long orderId) {
        urgeService.urge(orderId, actorAccessor.requireActor());
        return ApiResponse.success();
    }
}
