package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ActivityDtos {
    private ActivityDtos() { }

    public record CategoryDto(UUID id, String name, boolean active) { }

    /** Fields shared by create and update. Dates are validated in the service (end must not precede start). */
    public record ActivityForm(@NotNull UUID ministryId, @NotNull UUID categoryId, @NotBlank @Size(max = 200) String title,
                               @Size(max = 4000) String description, @Size(max = 4000) String expectedOutcomes,
                               @Size(max = 500) String targetAudience, Activity.PlanLevel planLevel,
                               @NotNull Instant startAt, @NotNull Instant endAt, @Size(max = 300) String location,
                               @Min(0) Integer expectedAttendance, @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal estimatedBudget,
                               @Size(max = 2000) String requiredResources, Activity.Priority priority) { }

    public record Summary(UUID id, UUID ministryId, String ministryName, String title, String categoryName, String status, String priority,
                          Instant startAt, Instant endAt, String location, PersonRef owner, int progressPercent, boolean requiresApproval) { }

    /** What the caller may do right now. The server re-checks every action. */
    public record Capabilities(boolean edit, boolean submit, boolean decide, boolean start, boolean delay, boolean resume,
                               boolean complete, boolean cancel, boolean updateProgress, boolean manageAssignments, boolean manageTasks) { }

    public record AssignmentDto(UUID id, PersonRef user, String role, Instant assignedAt) { }

    public record TaskDto(UUID id, String title, String description, PersonRef assignee, LocalDate dueDate, String status, Instant completedAt) { }

    public record ProgressDto(UUID id, String type, String fromStatus, String toStatus, Integer progressPercent, String note,
                              PersonRef by, Instant at) { }

    public record ApprovalDto(UUID id, String decision, String comments, PersonRef by, Instant at) { }

    public record Conflict(UUID activityId, String title, String ministryName, Instant startAt, Instant endAt, String kind) { }

    public record Detail(Summary summary, UUID categoryId, String description, String expectedOutcomes, String targetAudience,
                         String planLevel, Integer expectedAttendance, BigDecimal estimatedBudget, String requiredResources,
                         String statusReason, String completionSummary, Instant completedAt, String cancellationReason,
                         PersonRef createdBy, Instant createdAt, Capabilities can, List<AssignmentDto> assignments,
                         List<TaskDto> tasks, List<ProgressDto> history, List<ApprovalDto> approvals, List<Conflict> conflicts,
                         List<com.cfap.ministrytrack.objectives.ObjectiveDtos.Ref> objectives) { }

    public record ObjectivesRequest(@NotNull List<UUID> objectiveIds) { }

    public record CalendarEvent(UUID id, String title, UUID ministryId, String ministryName, Instant startAt, Instant endAt,
                                String location, String status, String priority) { }

    public record Transition(@NotNull Action action, @Size(max = 4000) String reason) {
        public enum Action { SUBMIT, START, DELAY, RESUME, COMPLETE, CANCEL }
    }

    public record Decision(@NotNull ActivityApproval.Decision decision, @Size(max = 2000) String comments) { }

    public record ProgressEntry(@NotNull ActivityProgress.Type type, @NotBlank @Size(max = 4000) String note,
                                @Min(0) @Max(99) Integer progressPercent) { }

    public record AssignRequest(@NotNull UUID userId, @NotNull ActivityAssignment.Role role) { }

    public record TaskRequest(@NotBlank @Size(max = 200) String title, @Size(max = 2000) String description, UUID assigneeId, LocalDate dueDate) { }

    public record TaskUpdate(@Size(max = 200) String title, @Size(max = 2000) String description, UUID assigneeId, Boolean clearAssignee,
                             LocalDate dueDate, ActivityTask.Status status) { }
}
