package com.dhu.fix.health;

import com.dhu.fix.common.result.ApiResponse;
import org.springframework.boot.availability.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class HealthController {
    private final ApplicationAvailability availability;
    private final DatabaseHealthProbe database;
    public HealthController(ApplicationAvailability availability,DatabaseHealthProbe database) {this.availability=availability;this.database=database;}
    private ResponseEntity<ApiResponse<Map<String,String>>> response(boolean up) {
        int status=up?200:503;
        return ResponseEntity.status(status).body(new ApiResponse<>(status,up?"操作成功":"服务未就绪",Map.of("status",up?"UP":"DOWN")));
    }
    @GetMapping("/liveness")
    public ResponseEntity<ApiResponse<Map<String,String>>> liveness() {return response(availability.getLivenessState()==LivenessState.CORRECT);}
    @GetMapping("/readiness")
    public ResponseEntity<ApiResponse<Map<String,String>>> readiness() {
        return response(availability.getReadinessState()==ReadinessState.ACCEPTING_TRAFFIC && database.isReady());
    }
}
