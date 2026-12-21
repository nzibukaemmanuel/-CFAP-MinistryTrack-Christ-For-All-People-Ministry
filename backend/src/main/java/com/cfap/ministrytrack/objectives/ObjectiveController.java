package com.cfap.ministrytrack.objectives;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.objectives.ObjectiveDtos.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/objectives")
@Tag(name = "Objectives")
public class ObjectiveController {
    private final ObjectiveService service;

    public ObjectiveController(ObjectiveService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PageResponse<Summary>> list(@RequestParam(required = false) String q, @RequestParam(required = false) String scope,
                                                   @RequestParam(required = false) UUID ministryId, @RequestParam(required = false) String status,
                                                   @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.ASC, "scope").and(Sort.by("title")).and(Sort.by("id")));
        return ApiResponse.ok(PageResponse.of(service.search(q, scope, ministryId, status, pageable), s -> s));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('OBJECTIVE_CHURCH_MANAGE','OBJECTIVE_MINISTRY_MANAGE')")
    public ApiResponse<Detail> create(@Valid @RequestBody ObjectiveForm body) { return ApiResponse.ok(service.create(body)); }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Detail> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('OBJECTIVE_CHURCH_MANAGE','OBJECTIVE_MINISTRY_MANAGE')")
    public ApiResponse<Detail> update(@PathVariable UUID id, @Valid @RequestBody ObjectiveForm body) { return ApiResponse.ok(service.update(id, body)); }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyAuthority('OBJECTIVE_CHURCH_MANAGE','OBJECTIVE_MINISTRY_MANAGE')")
    public ApiResponse<Detail> status(@PathVariable UUID id, @Valid @RequestBody StatusRequest body) { return ApiResponse.ok(service.setStatus(id, body.status())); }

    @PostMapping("/{id}/indicators")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('OBJECTIVE_CHURCH_MANAGE','OBJECTIVE_MINISTRY_MANAGE')")
    public ApiResponse<Detail> addIndicator(@PathVariable UUID id, @Valid @RequestBody IndicatorForm body) { return ApiResponse.ok(service.addIndicator(id, body)); }

    @PutMapping("/{id}/indicators/{indicatorId}")
    @PreAuthorize("hasAnyAuthority('OBJECTIVE_CHURCH_MANAGE','OBJECTIVE_MINISTRY_MANAGE')")
    public ApiResponse<Detail> updateIndicator(@PathVariable UUID id, @PathVariable UUID indicatorId, @Valid @RequestBody IndicatorForm body) {
        return ApiResponse.ok(service.updateIndicator(id, indicatorId, body));
    }

    @PostMapping("/{id}/indicators/{indicatorId}/measurements")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('OBJECTIVE_CHURCH_MANAGE','OBJECTIVE_MINISTRY_MANAGE')")
    public ApiResponse<Detail> measure(@PathVariable UUID id, @PathVariable UUID indicatorId, @Valid @RequestBody MeasurementForm body) {
        return ApiResponse.ok(service.record(id, indicatorId, body));
    }
}
