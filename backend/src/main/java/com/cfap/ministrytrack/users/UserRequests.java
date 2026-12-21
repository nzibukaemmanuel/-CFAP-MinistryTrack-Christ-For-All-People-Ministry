package com.cfap.ministrytrack.users;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

public final class UserRequests {
    private UserRequests() { }

    public record CreateUser(@NotBlank @Email @Size(max = 255) String email,
                             @NotBlank @Size(max = 100) String firstName,
                             @NotBlank @Size(max = 100) String lastName,
                             @Size(max = 40) String phone,
                             @NotEmpty Set<String> roles) { }

    public record UpdateUser(@NotBlank @Size(max = 100) String firstName,
                             @NotBlank @Size(max = 100) String lastName,
                             @Size(max = 40) String phone) { }

    public record SetStatus(@NotNull Boolean enabled) { }

    public record SetRoles(@NotEmpty Set<String> roles) { }

    public record CreatedUser(UserDto user, String temporaryPassword) { }
}
