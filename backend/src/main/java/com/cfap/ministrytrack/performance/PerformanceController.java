package com.cfap.ministrytrack.performance;

import com.cfap.ministrytrack.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/ministries")
@Tag(name = "Performance")
public class PerformanceController {
    private final PerformanceService service;

    public PerformanceController(PerformanceService service) { this.service = service; }

    @GetMapping("/{id}/performance")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PerformanceService.Performance> get(@PathVariable UUID id) { return ApiResponse.ok(service.of(id)); }
}
