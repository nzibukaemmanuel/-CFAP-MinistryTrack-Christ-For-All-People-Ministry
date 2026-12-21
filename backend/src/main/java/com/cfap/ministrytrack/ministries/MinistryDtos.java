package com.cfap.ministrytrack.ministries;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class MinistryDtos {
    private MinistryDtos() { }

    public record PersonRef(UUID id, String name) { }

    /** {@code canManage*} flags tell the UI what this caller may do; the backend re-checks on every call. */
    public record MinistryDto(UUID id, String name, String description, String purpose, UUID categoryId, String categoryName,
                              PersonRef leader, LocalDate establishedOn, String status, long memberCount,
                              Instant createdAt, boolean canManage, boolean canManageMembers) { }

    public record CreateMinistry(@NotBlank @Size(max = 150) String name, @Size(max = 2000) String description,
                                 @Size(max = 2000) String purpose, UUID categoryId, UUID leaderId,
                                 @PastOrPresent LocalDate establishedOn) { }

    public record UpdateMinistry(@NotBlank @Size(max = 150) String name, @Size(max = 2000) String description,
                                 @Size(max = 2000) String purpose, UUID categoryId, @PastOrPresent LocalDate establishedOn) { }

    public record UpdateProfile(@Size(max = 2000) String description, @Size(max = 2000) String purpose) { }

    public record SetStatus(@NotNull Boolean active) { }

    public record SetLeader(UUID leaderId) { }

    public record CategoryDto(UUID id, String name, String description, boolean active) { }

    public record CategoryRequest(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description, Boolean active) { }
}
