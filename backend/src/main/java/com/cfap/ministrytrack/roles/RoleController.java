package com.cfap.ministrytrack.roles;

import com.cfap.ministrytrack.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/roles")
@Tag(name = "Roles")
public class RoleController {
    private final RoleRepository roles;

    public RoleController(RoleRepository roles) { this.roles = roles; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('USER_MANAGE', 'ROLE_MANAGE')")
    public ApiResponse<List<RoleDto>> list() {
        return ApiResponse.ok(roles.findAll().stream().map(RoleDto::from)
                .sorted(java.util.Comparator.comparing(RoleDto::code)).toList());
    }
}
