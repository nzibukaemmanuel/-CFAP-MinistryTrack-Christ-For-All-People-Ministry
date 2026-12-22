package com.cfap.ministrytrack.users;

import com.cfap.ministrytrack.auth.AuthController.LoginEvent;
import com.cfap.ministrytrack.auth.LoginHistoryRepository;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.users.UserRequests.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
public class UserController {
    private final UserService service;
    private final LoginHistoryRepository history;
    private final com.cfap.ministrytrack.auth.mfa.MfaService mfa;

    public UserController(UserService service, LoginHistoryRepository history, com.cfap.ministrytrack.auth.mfa.MfaService mfa) {
        this.mfa = mfa;
        this.service = service; this.history = history;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ApiResponse<PageResponse<UserDto>> list(@RequestParam(required = false) String q,
                                                   @RequestParam(required = false) Boolean enabled,
                                                   @RequestParam(required = false) String role,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size,
                                                   @RequestParam(defaultValue = "lastName") String sort) {
        String sortField = switch (sort) { case "email", "firstName", "createdAt", "lastLoginAt" -> sort; default -> "lastName"; };
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(sortField).and(Sort.by("id")));
        return ApiResponse.ok(PageResponse.of(service.search(q, enabled, role, pageable), u -> u));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('USER_MANAGE') and hasAuthority('ROLE_MANAGE')")
    public ApiResponse<CreatedUser> create(@Valid @RequestBody CreateUser body) {
        return ApiResponse.ok(service.create(body));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ApiResponse<UserDto> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ApiResponse<UserDto> update(@PathVariable UUID id, @Valid @RequestBody UpdateUser body) {
        return ApiResponse.ok(service.update(id, body));
    }

    @PostMapping("/{id}/mfa/reset")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetMfa(@PathVariable UUID id) {
        mfa.adminReset(com.cfap.ministrytrack.security.SecurityUtils.currentUserId().orElseThrow(), id);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ApiResponse<UserDto> status(@PathVariable UUID id, @Valid @RequestBody SetStatus body) {
        return ApiResponse.ok(service.setEnabled(id, body.enabled()));
    }

    @PutMapping("/{id}/roles")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public ApiResponse<UserDto> roles(@PathVariable UUID id, @Valid @RequestBody SetRoles body) {
        return ApiResponse.ok(service.setRoles(id, body.roles()));
    }

    @GetMapping("/{id}/login-history")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ApiResponse<PageResponse<LoginEvent>> loginHistory(@PathVariable UUID id,
                                                              @RequestParam(defaultValue = "0") int page,
                                                              @RequestParam(defaultValue = "20") int size) {
        var p = history.findByUserIdOrderByOccurredAtDesc(id, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return ApiResponse.ok(PageResponse.of(p, h -> new LoginEvent(h.getOccurredAt(), h.isSuccess(),
                h.getFailureReason(), h.getIpAddress(), h.getUserAgent())));
    }
}
