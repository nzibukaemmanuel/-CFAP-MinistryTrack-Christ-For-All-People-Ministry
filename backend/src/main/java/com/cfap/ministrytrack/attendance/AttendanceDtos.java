package com.cfap.ministrytrack.attendance;

import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class AttendanceDtos {
    private AttendanceDtos() { }

    public record RecordForm(UUID userId, @Size(max = 200) String participantName, @NotNull AttendanceRecord.Category category, Boolean firstTime, Boolean present) { }

    public record SessionForm(@NotNull @PastOrPresent LocalDate sessionDate, @Size(max = 200) String title, @Min(0) @Max(1000000) Integer aggregateCount,
                              @Min(0) @Max(1000000) Integer visitorCount, @Min(0) @Max(1000000) Integer firstTimerCount, @Min(0) @Max(1000000) Integer volunteerCount,
                              @Size(max = 1000) String notes, @Valid @Size(max = 500) List<RecordForm> records) { }

    public record VoidRequest(@NotBlank @Size(max = 1000) String reason) { }

    public record FeedbackForm(@Min(1) @Max(5) int rating, @Size(max = 2000) String comments) { }

    public record SessionDto(UUID id, LocalDate sessionDate, String title, int total, Integer aggregateCount, int namedPresent, int visitors, int firstTimers,
                             int volunteers, String notes, PersonRef recordedBy, Instant createdAt, boolean voided, String voidReason, boolean canVoid) { }

    public record AttendanceSummary(UUID activityId, String activityTitle, List<SessionDto> sessions, int sessionCount, int totalAttendance, double averageAttendance,
                                    int firstTimers, boolean canRecord, boolean canViewIndividual) { }

    /** Named attendance: only returned to people allowed to see individual data. */
    public record RecordDto(UUID id, UUID userId, String name, String category, boolean firstTime, boolean present) { }

    public record FeedbackDto(int rating, String comments) { }

    /** Ratings are anonymous: comments never carry the author's name. Statistics are for leaders, church-wide viewers and the coordinator. */
    public record Engagement(boolean interested, Integer interestCount, boolean canRegisterInterest, boolean canGiveFeedback, FeedbackDto mine, Integer feedbackCount,
                             Double averageRating, int[] distribution, List<String> comments) { }

    public record MonthRow(String month, int sessions, int attendance, int firstTimers) { }
    public record MemberRow(UUID userId, String name, int sessionsAttended) { }
    public record Participation(UUID ministryId, String ministryName, int sessions, int totalAttendance, double averageAttendance, int firstTimers,
                                Double averageRating, List<MonthRow> months, List<MemberRow> members, boolean canViewIndividual) { }
}
