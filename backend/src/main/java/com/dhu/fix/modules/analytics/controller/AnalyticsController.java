package com.dhu.fix.modules.analytics.controller;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.result.ApiResponse;
import com.dhu.fix.modules.analytics.service.AnalyticsService;
import com.dhu.fix.modules.analytics.vo.CampusOptionVO;
import com.dhu.fix.modules.analytics.vo.MaterialCostStatVO;
import com.dhu.fix.modules.analytics.vo.OverviewStatisticsVO;
import com.dhu.fix.modules.analytics.vo.TrendPointVO;
import com.dhu.fix.modules.analytics.vo.WorkerEfficiencyVO;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/statistics")
public class AnalyticsController {

    private final ActorAccessor actorAccessor;
    private final AnalyticsService analyticsService;

    public AnalyticsController(ActorAccessor actorAccessor, AnalyticsService analyticsService) {
        this.actorAccessor = actorAccessor;
        this.analyticsService = analyticsService;
    }

    @GetMapping("/campus-options")
    public ApiResponse<List<CampusOptionVO>> campusOptions() {
        return ApiResponse.success(analyticsService.listCampusOptions(actorAccessor.requireActor()));
    }

    @GetMapping("/overview")
    public ApiResponse<OverviewStatisticsVO> overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long campusId,
            @RequestParam(required = false) Long categoryId) {
        return ApiResponse.success(analyticsService.getOverview(startDate, endDate, campusId, categoryId, actorAccessor.requireActor()));
    }

    @GetMapping("/trends")
    public ApiResponse<List<TrendPointVO>> trends(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long campusId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false, defaultValue = "DAY") String granularity) {
        return ApiResponse.success(analyticsService.getTrends(startDate, endDate, campusId, categoryId, granularity, actorAccessor.requireActor()));
    }

    @GetMapping("/workers")
    public ApiResponse<List<WorkerEfficiencyVO>> workers(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long campusId,
            @RequestParam(required = false) Long categoryId) {
        return ApiResponse.success(analyticsService.getWorkerEfficiency(startDate, endDate, campusId, categoryId, actorAccessor.requireActor()));
    }

    @GetMapping("/materials")
    public ApiResponse<List<MaterialCostStatVO>> materials(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long campusId,
            @RequestParam(required = false) Long categoryId) {
        return ApiResponse.success(analyticsService.getMaterialCosts(startDate, endDate, campusId, categoryId, actorAccessor.requireActor()));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long campusId,
            @RequestParam(required = false) Long categoryId) {
        String csv = analyticsService.exportOverviewCsv(startDate, endDate, campusId, categoryId, actorAccessor.requireActor());
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"dhu-fix-statistics.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(bytes);
    }
}
