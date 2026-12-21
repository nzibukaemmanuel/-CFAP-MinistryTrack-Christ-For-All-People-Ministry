package com.cfap.ministrytrack.reports;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.reports.ReportDtos.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Reports")
public class ReportController {
    private final ReportService service;

    public ReportController(ReportService service) { this.service = service; }

    @GetMapping("/reports")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PageResponse<Summary>> list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID ministryId,
                                                   @RequestParam(required = false) UUID activityId, @RequestParam(defaultValue = "false") boolean needsMyReview,
                                                   @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "updatedAt").and(Sort.by("id")));
        return ApiResponse.ok(PageResponse.of(service.search(status, ministryId, activityId, needsMyReview, pageable), s -> s));
    }

    @GetMapping("/activities/{activityId}/reports")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<VersionRef>> forActivity(@PathVariable UUID activityId) { return ApiResponse.ok(service.forActivity(activityId)); }

    @PostMapping("/activities/{activityId}/reports")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('REPORT_SUBMIT')")
    public ApiResponse<Detail> create(@PathVariable UUID activityId) { return ApiResponse.ok(service.create(activityId)); }

    @GetMapping("/reports/{id}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Detail> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @PutMapping("/reports/{id}")
    @PreAuthorize("hasAuthority('REPORT_SUBMIT')")
    public ApiResponse<Detail> update(@PathVariable UUID id, @Valid @RequestBody ReportForm body) { return ApiResponse.ok(service.update(id, body)); }

    @PostMapping("/reports/{id}/submit")
    @PreAuthorize("hasAuthority('REPORT_SUBMIT')")
    public ApiResponse<Detail> submit(@PathVariable UUID id) { return ApiResponse.ok(service.submit(id)); }

    @PostMapping("/reports/{id}/review")
    @PreAuthorize("hasAuthority('REPORT_REVIEW')")
    public ApiResponse<Detail> review(@PathVariable UUID id, @Valid @RequestBody ReviewRequest body) { return ApiResponse.ok(service.review(id, body)); }
}
