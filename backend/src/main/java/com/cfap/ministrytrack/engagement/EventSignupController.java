package com.cfap.ministrytrack.engagement;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * "I'm coming": visitors tell the church they plan to attend an event. Only a name and one way to reach them are kept, with the time
 * they agreed, and both are blanked 30 days after the event; the head-count stays. Staff see sign-ups only for events they look after.
 */
@RestController
@Tag(name = "Event sign-ups")
public class EventSignupController {
    private static final Logger log = LoggerFactory.getLogger(EventSignupController.class);
    static final int KEEP_DAYS = 30;

    public record SignupForm(@NotBlank @Size(max = 100) String name, @NotBlank @Size(max = 160) String contact, @NotNull @Min(1) @Max(10) Integer guests,
                             @NotNull Boolean consent, @NotBlank String challengeToken, @NotBlank String challengeAnswer, String website) { }
    public record Signup(UUID id, String name, String contact, int guests, Instant createdAt) { }
    public record SignupList(long people, long guests, boolean contactsKept, List<Signup> items) { }
    public record Counts(long people, long guests) { }

    private final JdbcTemplate jdbc;
    private final PublicGuard guard;

    public EventSignupController(JdbcTemplate jdbc, PublicGuard guard) { this.jdbc = jdbc; this.guard = guard; }

    @PostMapping("/api/v1/public/portal/events/{id}/signup")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Tell the church you are coming to an upcoming event (no sign-in)")
    @Transactional
    public ApiResponse<Counts> signUpActivity(@PathVariable UUID id, @Valid @RequestBody SignupForm f, HttpServletRequest req) {
        guard.limit(req.getRemoteAddr(), "signup");
        guard.check(f.challengeToken(), f.challengeAnswer(), f.website());
        Long open = jdbc.queryForObject("select count(*) from activities a join ministries m on m.id = a.ministry_id where a.id = ? and a.status in ('APPROVED', 'IN_PROGRESS') "
                + "and a.portal_visible = true and m.status = 'ACTIVE' and a.end_at >= ?", Long.class, id, Timestamp.from(Instant.now()));
        if (open == null || open == 0) throw new NotFoundException("Event not found");
        save("activity_id", id, f);
        return ApiResponse.ok(counts("activity_id", id));
    }

    @PostMapping("/api/v1/public/portal/event-posts/{id}/signup")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Tell the church you are coming to a posted event (no sign-in)")
    @Transactional
    public ApiResponse<Counts> signUpPost(@PathVariable UUID id, @Valid @RequestBody SignupForm f, HttpServletRequest req) {
        guard.limit(req.getRemoteAddr(), "signup");
        guard.check(f.challengeToken(), f.challengeAnswer(), f.website());
        Long open = jdbc.queryForObject("select count(*) from portal_posts where id = ? and kind = 'EVENT' and status = 'PUBLISHED' and (expires_at is null or expires_at > ?) "
                + "and (event_at is null or event_at > ?)", Long.class, id, Timestamp.from(Instant.now()), Timestamp.from(Instant.now().minusSeconds(6 * 3600)));
        if (open == null || open == 0) throw new NotFoundException("Event not found");
        save("post_id", id, f);
        return ApiResponse.ok(counts("post_id", id));
    }

    private void save(String column, UUID target, SignupForm f) {
        if (!Boolean.TRUE.equals(f.consent())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CONSENT_REQUIRED", "Please agree that the church may keep your name and contact to plan for the event");
        String contact = Contacts.normalise(f.contact(), true);
        // the same person signing up again just updates their sign-up
        int n = jdbc.update("update event_rsvps set name = ?, guests = ? where " + column + " = ? and contact = ?", f.name().trim(), f.guests(), target, contact);
        if (n == 0) jdbc.update("insert into event_rsvps (id, " + column + ", name, contact, guests, consent_at) values (?,?,?,?,?,?)",
                UUID.randomUUID(), target, f.name().trim(), contact, f.guests(), Timestamp.from(Instant.now()));
    }

    private Counts counts(String column, UUID target) {
        return jdbc.queryForObject("select count(*), coalesce(sum(guests), 0) from event_rsvps where " + column + " = ?", (rs, i) -> new Counts(rs.getLong(1), rs.getLong(2)), target);
    }

    @GetMapping("/api/v1/public/portal/signup-counts")
    @Operation(summary = "How many people have said they are coming (numbers only)")
    @Transactional(readOnly = true)
    public ApiResponse<java.util.Map<UUID, Long>> publicCounts() {
        java.util.Map<UUID, Long> m = new java.util.HashMap<>();
        jdbc.query("select coalesce(activity_id, post_id), count(*) from event_rsvps group by coalesce(activity_id, post_id)", rs -> { m.put(rs.getObject(1, UUID.class), rs.getLong(2)); });
        return ApiResponse.ok(m);
    }

    @GetMapping("/api/v1/portal/signups")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Who is coming to one event (only for people who look after that event)")
    @Transactional(readOnly = true)
    public ApiResponse<SignupList> list(@RequestParam(required = false) UUID activityId, @RequestParam(required = false) UUID postId) {
        if ((activityId == null) == (postId == null)) throw new ApiException(HttpStatus.BAD_REQUEST, "TARGET_REQUIRED", "Choose one event");
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        boolean broad = SecurityUtils.isSystemAdmin() || SecurityUtils.hasAuthority("PORTAL_MANAGE") || SecurityUtils.hasAuthority("ACTIVITY_APPROVE");
        boolean allowed = broad;
        if (!allowed && activityId != null) {
            Long n = jdbc.queryForObject("select count(*) from activities a join ministries m on m.id = a.ministry_id where a.id = ? and m.leader_id = ?", Long.class, activityId, me);
            allowed = n != null && n > 0;
        } else if (!allowed) {
            Long n = jdbc.queryForObject("select count(*) from portal_posts where id = ? and created_by = ?", Long.class, postId, me);
            allowed = n != null && n > 0;
        }
        if (!allowed) throw new NotFoundException("Event not found");
        String column = activityId != null ? "activity_id" : "post_id";
        UUID target = activityId != null ? activityId : postId;
        List<Signup> items = jdbc.query("select id, name, contact, guests, created_at, contact_purged_at from event_rsvps where " + column + " = ? order by created_at",
                (rs, i) -> new Signup(rs.getObject(1, UUID.class), rs.getTimestamp(6) == null ? rs.getString(2) : null, rs.getTimestamp(6) == null ? rs.getString(3) : null,
                        rs.getInt(4), rs.getTimestamp(5).toInstant()), target);
        long guests = items.stream().mapToLong(Signup::guests).sum();
        boolean kept = items.stream().anyMatch(s -> s.name() != null);
        return ApiResponse.ok(new SignupList(items.size(), guests, kept, items));
    }

    /** Names and contacts are not kept for ever: 30 days after the event they are blanked and only the head-count remains. */
    @Scheduled(cron = "${cfap.signups.purge-cron:0 30 3 * * *}")
    @Transactional
    public void purge() {
        Timestamp cutoff = Timestamp.from(Instant.now().minus(KEEP_DAYS, ChronoUnit.DAYS));
        int a = jdbc.update("update event_rsvps set name = '', contact = '', contact_purged_at = ? where contact_purged_at is null and activity_id in (select id from activities where end_at < ?)", Timestamp.from(Instant.now()), cutoff);
        int p = jdbc.update("update event_rsvps set name = '', contact = '', contact_purged_at = ? where contact_purged_at is null and post_id in (select id from portal_posts where coalesce(event_at, published_at, created_at) < ?)", Timestamp.from(Instant.now()), cutoff);
        if (a + p > 0) log.info("Blanked contact details of {} event sign-ups older than {} days", a + p, KEEP_DAYS);
    }
}
