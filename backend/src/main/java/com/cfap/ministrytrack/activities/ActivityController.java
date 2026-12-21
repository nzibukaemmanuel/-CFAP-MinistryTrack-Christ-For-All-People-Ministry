package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.activities.ActivityDtos.*;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Activities")
public class ActivityController {
    private final ActivityService service;
    private final ActivityWorkService work;

    public ActivityController(ActivityService service, ActivityWorkService work) { this.service = service; this.work = work; }

    @GetMapping("/activity-categories")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<CategoryDto>> categories() { return ApiResponse.ok(service.categories()); }

    @GetMapping("/activities")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PageResponse<Summary>> list(@RequestParam(required = false) String q, @RequestParam(required = false) UUID ministryId,
                                                   @RequestParam(required = false) String status, @RequestParam(required = false) Instant from,
                                                   @RequestParam(required = false) Instant to, @RequestParam(defaultValue = "false") boolean mine,
                                                   @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "startAt").and(Sort.by("id")));
        return ApiResponse.ok(PageResponse.of(service.search(q, ministryId, status, from, to, mine, pageable), s -> s));
    }

    @GetMapping("/activities/calendar")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<CalendarEvent>> calendar(@RequestParam Instant from, @RequestParam Instant to, @RequestParam(required = false) UUID ministryId) {
        return ApiResponse.ok(service.calendar(from, to, ministryId));
    }

    @PostMapping("/activities")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ACTIVITY_PLAN')")
    public ApiResponse<Detail> create(@Valid @RequestBody ActivityForm body) { return ApiResponse.ok(service.create(body)); }

    @GetMapping("/activities/{id}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Detail> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @PutMapping("/activities/{id}")
    @PreAuthorize("hasAuthority('ACTIVITY_PLAN')")
    public ApiResponse<Detail> update(@PathVariable UUID id, @Valid @RequestBody ActivityForm body) { return ApiResponse.ok(service.update(id, body)); }

    @PostMapping("/activities/{id}/transitions")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Detail> transition(@PathVariable UUID id, @Valid @RequestBody Transition body) { return ApiResponse.ok(service.transition(id, body)); }

    @PostMapping("/activities/{id}/decision")
    @PreAuthorize("hasAuthority('ACTIVITY_APPROVE')")
    public ApiResponse<Detail> decide(@PathVariable UUID id, @Valid @RequestBody Decision body) { return ApiResponse.ok(service.decide(id, body)); }

    @PostMapping("/activities/{id}/progress")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Detail> progress(@PathVariable UUID id, @Valid @RequestBody ProgressEntry body) { return ApiResponse.ok(work.addProgress(id, body)); }

    @PostMapping("/activities/{id}/assignments")
    @PreAuthorize("hasAuthority('ACTIVITY_PLAN')")
    public ApiResponse<Detail> assign(@PathVariable UUID id, @Valid @RequestBody AssignRequest body) { return ApiResponse.ok(work.assign(id, body)); }

    @DeleteMapping("/activities/{id}/assignments/{assignmentId}")
    @PreAuthorize("hasAuthority('ACTIVITY_PLAN')")
    public ApiResponse<Detail> unassign(@PathVariable UUID id, @PathVariable UUID assignmentId) { return ApiResponse.ok(work.unassign(id, assignmentId)); }

    @PutMapping("/activities/{id}/objectives")
    @PreAuthorize("hasAuthority('ACTIVITY_PLAN')")
    public ApiResponse<Detail> objectives(@PathVariable UUID id, @Valid @RequestBody ObjectivesRequest body) { return ApiResponse.ok(work.setObjectives(id, body)); }

    @PostMapping("/activities/{id}/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Detail> addTask(@PathVariable UUID id, @Valid @RequestBody TaskRequest body) { return ApiResponse.ok(work.addTask(id, body)); }

    @PatchMapping("/activities/{id}/tasks/{taskId}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Detail> updateTask(@PathVariable UUID id, @PathVariable UUID taskId, @Valid @RequestBody TaskUpdate body) {
        return ApiResponse.ok(work.updateTask(id, taskId, body));
    }
}
