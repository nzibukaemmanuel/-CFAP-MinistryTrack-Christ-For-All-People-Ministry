package com.cfap.ministrytrack.feedback;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.notifications.Notifier;
import com.cfap.ministrytrack.security.SecurityUtils;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * General feedback to church leadership. Anyone signed in can send it; people holding FEEDBACK_VIEW read and review it.
 * An anonymous message never stores who sent it, so it cannot be traced even by an administrator.
 */
@RestController
@RequestMapping("/api/v1/feedback")
@Tag(name = "Feedback")
public class FeedbackController {
    public record SubmitForm(@NotNull @Pattern(regexp = "SUGGESTION|PROBLEM|PRAISE|QUESTION") String category,
                             @NotBlank @Size(max = 150) String subject, @NotBlank @Size(max = 4000) String message, Boolean anonymous) { }
    public record FeedbackDto(UUID id, String category, String subject, String message, String status, String from, Instant createdAt, String reviewedBy, Instant reviewedAt) { }
    public record Received(UUID id, String message) { }

    private final JdbcTemplate jdbc;
    private final Notifier notifier;
    private final AuditService audit;

    public FeedbackController(JdbcTemplate jdbc, Notifier notifier, AuditService audit) { this.jdbc = jdbc; this.notifier = notifier; this.audit = audit; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    @Transactional
    public ApiResponse<Received> submit(@Valid @RequestBody SubmitForm f) {
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        boolean anon = Boolean.TRUE.equals(f.anonymous());
        UUID id = UUID.randomUUID();
        jdbc.update("insert into feedback_messages (id, user_id, category, subject, message, created_at) values (?,?,?,?,?,?)",
                id, anon ? null : me, f.category(), f.subject().trim(), f.message().trim(), Timestamp.from(Instant.now()));
        notifier.toPermission("FEEDBACK_VIEW", anon ? null : me, "FEEDBACK_RECEIVED", "New feedback", f.subject().trim(), "FEEDBACK", id);
        return ApiResponse.ok(new Received(id, "Thank you. Your feedback was sent" + (anon ? " anonymously." : ".")));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('FEEDBACK_VIEW')")
    @Transactional(readOnly = true)
    public ApiResponse<PageResponse<FeedbackDto>> list(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        int s = Math.min(Math.max(size, 1), 100), p = Math.max(page, 0);
        String where = status == null || status.isBlank() ? "" : " where f.status = ?";
        Object[] args = status == null || status.isBlank() ? new Object[0] : new Object[] {status};
        long total = jdbc.queryForObject("select count(*) from feedback_messages f" + where, Long.class, args);
        Object[] a2 = java.util.stream.Stream.concat(java.util.Arrays.stream(args), java.util.stream.Stream.of(s, p * s)).toArray();
        List<FeedbackDto> rows = jdbc.query("select f.id, f.category, f.subject, f.message, f.status, f.created_at, f.reviewed_at, "
                        + "case when f.user_id is null then null else u.first_name || ' ' || u.last_name end, r.first_name || ' ' || r.last_name "
                        + "from feedback_messages f left join users u on u.id = f.user_id left join users r on r.id = f.reviewed_by" + where
                        + " order by f.created_at desc limit ? offset ?",
                (rs, i) -> new FeedbackDto(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(8), rs.getTimestamp(6).toInstant(), rs.getString(9), rs.getTimestamp(7) == null ? null : rs.getTimestamp(7).toInstant()), a2);
        int pages = (int) Math.ceil(total / (double) s);
        return ApiResponse.ok(new PageResponse<>(rows, p, s, total, pages));
    }

    @PostMapping("/{id}/review")
    @PreAuthorize("hasAuthority('FEEDBACK_VIEW')")
    @Transactional
    public ApiResponse<Void> review(@PathVariable UUID id) {
        int n = jdbc.update("update feedback_messages set status = 'REVIEWED', reviewed_by = ?, reviewed_at = ? where id = ? and status = 'NEW'",
                SecurityUtils.currentUserId().orElseThrow(), Timestamp.from(Instant.now()), id);
        if (n == 0 && jdbc.queryForObject("select count(*) from feedback_messages where id = ?", Long.class, id) == 0) throw new NotFoundException("Feedback not found");
        audit.record("FEEDBACK_REVIEWED", "FEEDBACK", id, null);
        return ApiResponse.ok(null);
    }
}
