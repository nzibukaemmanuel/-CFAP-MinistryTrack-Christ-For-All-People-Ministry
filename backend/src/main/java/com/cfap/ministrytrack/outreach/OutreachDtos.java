package com.cfap.ministrytrack.outreach;

import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class OutreachDtos {
    private OutreachDtos() { }

    public record IndicatorDto(String code, String label, String type) { }

    public record OutreachForm(@NotNull OutreachRecord.Type type, @NotBlank String indicator, @NotNull LocalDate periodStart, @NotNull LocalDate periodEnd,
                               @Min(0) @Max(100000000) Integer quantity, @Size(max = 4000) String narrative, Boolean confidential, UUID activityId) { }

    public record VoidRequest(@NotBlank @Size(max = 1000) String reason) { }

    /** {@code narrative} is null when a confidential narrative is hidden from the caller. */
    public record OutreachDto(UUID id, UUID ministryId, String type, String indicator, String indicatorLabel, LocalDate periodStart, LocalDate periodEnd,
                              Integer quantity, String narrative, boolean narrativeHidden, boolean confidential, UUID activityId, String activityTitle, PersonRef submittedBy,
                              Instant createdAt, boolean voided, String voidReason, boolean canVoid) { }

    public record Total(String type, String indicator, String label, long quantity, long records) { }

    public record MinistryTotal(UUID ministryId, String ministryName, String indicator, String label, long quantity) { }

    public record Summary(LocalDate from, LocalDate to, List<Total> totals, List<MinistryTotal> byMinistry) { }
}
