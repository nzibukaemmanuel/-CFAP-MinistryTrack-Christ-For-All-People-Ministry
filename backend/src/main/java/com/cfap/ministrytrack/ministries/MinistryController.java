package com.cfap.ministrytrack.ministries;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.ministries.MinistryDtos.*;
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
@Tag(name = "Ministries")
public class MinistryController {
    private final MinistryService service;

    public MinistryController(MinistryService service) { this.service = service; }

    @GetMapping("/ministries")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PageResponse<MinistryDto>> list(@RequestParam(required = false) String q,
                                                       @RequestParam(required = false) String status,
                                                       @RequestParam(required = false) UUID categoryId,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("name").and(Sort.by("id")));
        return ApiResponse.ok(PageResponse.of(service.search(q, status, categoryId, pageable), m -> m));
    }

    @PostMapping("/ministries")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MINISTRY_MANAGE')")
    public ApiResponse<MinistryDto> create(@Valid @RequestBody CreateMinistry body) { return ApiResponse.ok(service.create(body)); }

    @GetMapping("/ministries/{id}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<MinistryDto> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @PutMapping("/ministries/{id}")
    @PreAuthorize("hasAuthority('MINISTRY_MANAGE')")
    public ApiResponse<MinistryDto> update(@PathVariable UUID id, @Valid @RequestBody UpdateMinistry body) {
        return ApiResponse.ok(service.update(id, body));
    }

    @PatchMapping("/ministries/{id}/profile")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<MinistryDto> profile(@PathVariable UUID id, @Valid @RequestBody UpdateProfile body) {
        return ApiResponse.ok(service.updateProfile(id, body));
    }

    @PatchMapping("/ministries/{id}/status")
    @PreAuthorize("hasAuthority('MINISTRY_MANAGE')")
    public ApiResponse<MinistryDto> status(@PathVariable UUID id, @Valid @RequestBody SetStatus body) {
        return ApiResponse.ok(service.setActive(id, body.active()));
    }

    @PutMapping("/ministries/{id}/leader")
    @PreAuthorize("hasAuthority('MINISTRY_MANAGE')")
    public ApiResponse<MinistryDto> leader(@PathVariable UUID id, @RequestBody SetLeader body) {
        return ApiResponse.ok(service.setLeader(id, body.leaderId()));
    }

    @GetMapping("/ministries/leader-candidates")
    @PreAuthorize("hasAuthority('MINISTRY_MANAGE')")
    public ApiResponse<List<PersonRef>> leaderCandidates(@RequestParam(required = false) String q) {
        return ApiResponse.ok(service.leaderCandidates(q));
    }

    @GetMapping("/ministry-categories")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<CategoryDto>> categories() { return ApiResponse.ok(service.categories()); }

    @PostMapping("/ministry-categories")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    public ApiResponse<CategoryDto> createCategory(@Valid @RequestBody CategoryRequest body) { return ApiResponse.ok(service.createCategory(body)); }

    @PutMapping("/ministry-categories/{id}")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    public ApiResponse<CategoryDto> updateCategory(@PathVariable UUID id, @Valid @RequestBody CategoryRequest body) {
        return ApiResponse.ok(service.updateCategory(id, body));
    }
}
