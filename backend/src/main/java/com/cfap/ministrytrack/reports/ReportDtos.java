package com.cfap.ministrytrack.reports;

import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ReportDtos {
    private ReportDtos() { }

    /** Draft content; everything is optional while drafting and checked on submit. */
    public record ReportForm(@PastOrPresent LocalDate executedOn, @Size(max = 300) String location, @Min(0) Integer attendeeCount,
                             @Size(max = 4000) String achievements, @Size(max = 4000) String expectedOutcomes, @Size(max = 4000) String actualOutcomes,
                             @Size(max = 4000) String challenges, @Size(max = 4000) String lessonsLearned, @Size(max = 4000) String recommendations,
                             @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal actualExpenditure) { }

    public record ReviewRequest(@NotNull ActivityReport.Status decision, @Size(max = 4000) String comments) { }

    public record Summary(UUID id, UUID activityId, String activityTitle, UUID ministryId, String ministryName, int versionNo, String status,
                          PersonRef author, Instant submittedAt, Instant updatedAt) { }

    public record ReviewDto(UUID id, String level, String decision, String comments, PersonRef reviewer, Instant at) { }

    public record VersionRef(UUID id, int versionNo, String status) { }

    public record Capabilities(boolean edit, boolean submit, boolean reviewAsMinistry, boolean reviewAsChurch, boolean newVersion) { }

    public record Detail(Summary summary, LocalDate executedOn, String location, Integer attendeeCount, String achievements, String expectedOutcomes,
                         String actualOutcomes, String challenges, String lessonsLearned, String recommendations, BigDecimal actualExpenditure,
                         BigDecimal estimatedBudget, Capabilities can, List<ReviewDto> reviews, List<VersionRef> versions) { }
}
