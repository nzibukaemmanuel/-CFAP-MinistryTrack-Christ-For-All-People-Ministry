package com.cfap.ministrytrack.outreach;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.outreach.OutreachDtos.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Outreach")
public class OutreachController {
    private final OutreachService service;

    public OutreachController(OutreachService service) { this.service = service; }

    @GetMapping("/outreach/indicators")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<IndicatorDto>> indicators() { return ApiResponse.ok(service.indicators()); }

    @GetMapping("/outreach/summary")
    @PreAuthorize("hasAuthority('ANALYTICS_CHURCH')")
    public ApiResponse<Summary> church(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(service.churchSummary(from, to));
    }

    @GetMapping("/ministries/{id}/outreach")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PageResponse<OutreachDto>> list(@PathVariable UUID id, @RequestParam(required = false) String type,
                                                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "periodEnd").and(Sort.by("id")));
        return ApiResponse.ok(PageResponse.of(service.list(id, type, pageable), r -> r));
    }

    @PostMapping("/ministries/{id}/outreach")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('OUTREACH_SUBMIT')")
    public ApiResponse<OutreachDto> submit(@PathVariable UUID id, @Valid @RequestBody OutreachForm body) { return ApiResponse.ok(service.submit(id, body)); }

    @GetMapping("/ministries/{id}/outreach/summary")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Summary> ministrySummary(@PathVariable UUID id, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(service.ministrySummary(id, from, to));
    }

    @PostMapping("/outreach/{id}/void")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<OutreachDto> voidRecord(@PathVariable UUID id, @Valid @RequestBody VoidRequest body) { return ApiResponse.ok(service.voidRecord(id, body)); }
}
