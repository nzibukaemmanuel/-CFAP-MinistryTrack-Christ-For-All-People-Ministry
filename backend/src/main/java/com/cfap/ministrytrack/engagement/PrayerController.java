package com.cfap.ministrytrack.engagement;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.notifications.Notifier;
import com.cfap.ministrytrack.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Prayer requests from the public portal. Visitors may stay anonymous. Only people with PRAYER_MANAGE can read them; notifications
 * never carry the request text; closing a request clears the contact details. Every status change is audited.
 */
@RestController
@Tag(name = "Prayer requests")
public class PrayerController {
    public record PrayerForm(@Size(max = 100) String name, @Size(max = 160) String contact, @NotBlank @Size(max = 2000) String request,
                             @NotNull Boolean consent, @NotBlank String challengeToken, @NotBlank String challengeAnswer, String website) { }
    public record Prayer(UUID id, String name, String contact, String request, String status, String note, String handledBy, Instant handledAt, Instant createdAt) { }
    public record Handling(@NotNull @Pattern(regexp = "NEW|PRAYING|FOLLOWED_UP|CLOSED") String status, @Size(max = 500) String note) { }

    private final JdbcTemplate jdbc;
    private final PublicGuard guard;
    private final Notifier notifier;
    private final AuditService audit;

    public PrayerController(JdbcTemplate jdbc, PublicGuard guard, Notifier notifier, AuditService audit) { this.jdbc = jdbc; this.guard = guard; this.notifier = notifier; this.audit = audit; }

    @PostMapping("/api/v1/public/portal/prayer")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Send a prayer request (no sign-in; name and contact are optional)")
    @Transactional
    public ApiResponse<java.util.Map<String, Boolean>> submit(@Valid @RequestBody PrayerForm f, HttpServletRequest req) {
        guard.limit(req.getRemoteAddr(), "prayer");
        guard.check(f.challengeToken(), f.challengeAnswer(), f.website());
        if (!Boolean.TRUE.equals(f.consent())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CONSENT_REQUIRED", "Please agree that the prayer team may read your request");
        String contact = Contacts.normalise(f.contact(), false);
        UUID id = UUID.randomUUID();
        jdbc.update("insert into prayer_requests (id, name, contact, request, consent_at) values (?,?,?,?,?)", id,
                f.name() == null || f.name().isBlank() ? null : f.name().trim(), contact, f.request().trim(), Timestamp.from(Instant.now()));
        notifier.toPermission("PRAYER_MANAGE", null, "PRAYER_REQUEST", "New prayer request", "A new prayer request is waiting in Prayer requests.", "PRAYER_REQUEST", id);
        return ApiResponse.ok(java.util.Map.of("received", true));
    }

    @GetMapping("/api/v1/prayer")
    @PreAuthorize("hasAuthority('PRAYER_MANAGE')")
    @Operation(summary = "Prayer requests, newest first, optionally by status")
    @Transactional(readOnly = true)
    public ApiResponse<PageResponse<Prayer>> list(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        if (status != null && !status.isBlank() && !status.matches("NEW|PRAYING|FOLLOWED_UP|CLOSED")) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS", "Unknown status");
        int pageNo = Math.max(0, page), pageSize = Math.min(50, Math.max(1, size));
        List<Object> args = new ArrayList<>();
        String where = "";
        if (status != null && !status.isBlank()) { where = " where r.status = ?"; args.add(status); }
        Long total = jdbc.queryForObject("select count(*) from prayer_requests r" + where, Long.class, args.toArray());
        long count = total == null ? 0 : total;
        List<Prayer> items = jdbc.query("select r.id, r.name, r.contact, r.request, r.status, r.note, u.first_name || ' ' || u.last_name, r.handled_at, r.created_at "
                + "from prayer_requests r left join users u on u.id = r.handled_by" + where + " order by r.created_at desc limit " + pageSize + " offset " + ((long) pageNo * pageSize),
                (rs, i) -> new Prayer(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant(), rs.getTimestamp(9).toInstant()), args.toArray());
        return ApiResponse.ok(new PageResponse<>(items, pageNo, pageSize, count, (int) Math.ceil(count / (double) pageSize)));
    }

    @PutMapping("/api/v1/prayer/{id}")
    @PreAuthorize("hasAuthority('PRAYER_MANAGE')")
    @Operation(summary = "Mark a request as being prayed for, followed up or closed (closing clears the contact)")
    @Transactional
    public ApiResponse<Void> handle(@PathVariable UUID id, @Valid @RequestBody Handling h) {
        boolean closing = "CLOSED".equals(h.status());
        int n = jdbc.update("update prayer_requests set status = ?, note = ?, handled_by = ?, handled_at = ?" + (closing ? ", contact = null" : "") + " where id = ?",
                h.status(), h.note() == null || h.note().isBlank() ? null : h.note().trim(), SecurityUtils.currentUserId().orElseThrow(), Timestamp.from(Instant.now()), id);
        if (n == 0) throw new NotFoundException("Prayer request not found");
        audit.record("PRAYER_REQUEST_" + h.status(), "PRAYER_REQUEST", id, null);
        return ApiResponse.ok(null);
    }
}
