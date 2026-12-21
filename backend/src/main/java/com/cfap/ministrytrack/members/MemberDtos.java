package com.cfap.ministrytrack.members;

import com.cfap.ministrytrack.members.MinistryMember.MemberRole;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

public final class MemberDtos {
    private MemberDtos() { }

    /** {@code email} and {@code phone} are null unless the caller may manage this ministry's members (privacy). */
    public record MemberDto(UUID userId, String name, MemberRole memberRole, LocalDate joinedOn, LocalDate leftOn,
                            String email, String phone) { }

    public record AddMember(@NotNull UUID userId, MemberRole memberRole) { }

    public record ChangeRole(@NotNull MemberRole memberRole) { }

    public record Candidate(UUID id, String name, String email) { }
}
