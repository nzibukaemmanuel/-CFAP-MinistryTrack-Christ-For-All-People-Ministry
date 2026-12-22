package com.cfap.ministrytrack.users;

import com.cfap.ministrytrack.roles.Permission;
import com.cfap.ministrytrack.roles.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserDto(UUID id, String email, String firstName, String lastName, String phone, boolean enabled,
                      boolean mustChangePassword, boolean mfaEnabled, List<String> roles, List<String> permissions,
                      Instant lastLoginAt, Instant createdAt) {

    public static UserDto from(User u) {
        return new UserDto(u.getId(), u.getEmail(), u.getFirstName(), u.getLastName(), u.getPhone(), u.isEnabled(),
                u.isMustChangePassword(), u.isMfaEnabled(),
                u.getRoles().stream().map(Role::getCode).sorted().toList(),
                u.getRoles().stream().flatMap(r -> r.getPermissions().stream()).map(Permission::getCode)
                        .distinct().sorted().toList(),
                u.getLastLoginAt(), u.getCreatedAt());
    }
}
