package com.cfap.ministrytrack.roles;

import java.util.List;

public record RoleDto(String code, String name, String description, List<String> permissions) {
    public static RoleDto from(Role r) {
        return new RoleDto(r.getCode(), r.getName(), r.getDescription(),
                r.getPermissions().stream().map(Permission::getCode).sorted().toList());
    }
}
