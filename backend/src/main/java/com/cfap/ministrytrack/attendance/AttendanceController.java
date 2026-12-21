package com.cfap.ministrytrack.attendance;

import com.cfap.ministrytrack.attendance.AttendanceDtos.*;
import com.cfap.ministrytrack.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Attendance")
public class AttendanceController {
    private final AttendanceService service;

    public AttendanceController(AttendanceService service) { this.service = service; }

    @GetMapping("/activities/{id}/attendance")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<AttendanceSummary> summary(@PathVariable UUID id) { return ApiResponse.ok(service.summary(id)); }

    @PostMapping("/activities/{id}/attendance-sessions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ATTENDANCE_RECORD')")
    public ApiResponse<SessionDto> record(@PathVariable UUID id, @Valid @RequestBody SessionForm body) { return ApiResponse.ok(service.record(id, body)); }

    @GetMapping("/attendance-sessions/{id}/records")
    @PreAuthorize("hasAuthority('ATTENDANCE_VIEW_INDIVIDUAL')")
    public ApiResponse<List<RecordDto>> named(@PathVariable UUID id) { return ApiResponse.ok(service.named(id)); }

    @PostMapping("/attendance-sessions/{id}/void")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<SessionDto> voidSession(@PathVariable UUID id, @Valid @RequestBody VoidRequest body) { return ApiResponse.ok(service.voidSession(id, body)); }

    @GetMapping("/activities/{id}/engagement")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Engagement> engagement(@PathVariable UUID id) { return ApiResponse.ok(service.engagement(id)); }

    @PutMapping("/activities/{id}/feedback")
    @PreAuthorize("hasAuthority('FEEDBACK_SUBMIT')")
    public ApiResponse<Engagement> feedback(@PathVariable UUID id, @Valid @RequestBody FeedbackForm body) { return ApiResponse.ok(service.giveFeedback(id, body)); }

    @PutMapping("/activities/{id}/interest")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Engagement> interest(@PathVariable UUID id) { return ApiResponse.ok(service.setInterest(id, true)); }

    @DeleteMapping("/activities/{id}/interest")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Engagement> withdrawInterest(@PathVariable UUID id) { return ApiResponse.ok(service.setInterest(id, false)); }

    @GetMapping("/ministries/{id}/participation")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<Participation> participation(@PathVariable UUID id) { return ApiResponse.ok(service.participation(id)); }
}
