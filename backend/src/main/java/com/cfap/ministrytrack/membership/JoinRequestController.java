package com.cfap.ministrytrack.membership;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.members.MemberDtos.AddMember;
import com.cfap.ministrytrack.members.MemberService;
import com.cfap.ministrytrack.notifications.Notifier;
import com.cfap.ministrytrack.security.SecurityUtils;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.*;

/**
 * Self-service membership: anyone signed in can see the departments, ask to join one and withdraw the request.
 * The department's leader (or an administrator / someone with MINISTRY_MANAGE) approves or declines; approval adds the person
 * through the same rules as adding a member by hand. Nothing is deleted: every request and decision stays on record.
 */
@RestController
@RequestMapping("/api/v1/membership")
@PreAuthorize("isAuthenticated()")
@Tag(name = "Membership (self-service)")
public class JoinRequestController {
    public record DepartmentRow(UUID id, String name, String purpose, String leader, long memberCount, String myStatus) { }
    public record RequestForm(@NotNull UUID ministryId, @Size(max = 300) String message) { }
    public record DecisionForm(@NotNull @Pattern(regexp = "APPROVE|DECLINE") String decision, @Size(max = 500) String note) { }
    public record MyRequest(UUID id, UUID ministryId, String ministry, String status, String message, String decisionNote, Instant createdAt, Instant decidedAt) { }
    public record IncomingRequest(UUID id, UUID ministryId, String ministry, String person, String email, String message, Instant createdAt) { }

    private final JdbcTemplate jdbc;
    private final MemberService memberService;
    private final Notifier notifier;
    private final AuditService audit;

    public JoinRequestController(JdbcTemplate jdbc, MemberService memberService, Notifier notifier, AuditService audit) {
        this.jdbc = jdbc; this.memberService = memberService; this.notifier = notifier; this.audit = audit;
    }

    private static UUID me() { return SecurityUtils.currentUserId().orElseThrow(); }

    private static boolean managesAll() { return SecurityUtils.isSystemAdmin() || SecurityUtils.hasAuthority("MINISTRY_MANAGE"); }

    @GetMapping("/departments")
    @Transactional(readOnly = true)
    public ApiResponse<List<DepartmentRow>> departments() {
        return ApiResponse.ok(jdbc.query("select m.id, m.name, m.purpose, u.first_name || ' ' || u.last_name, "
                        + "(select count(*) from ministry_members mm where mm.ministry_id = m.id and mm.left_on is null), "
                        + "case when exists (select 1 from ministry_members x where x.ministry_id = m.id and x.user_id = ? and x.left_on is null) then 'MEMBER' "
                        + "when exists (select 1 from ministry_join_requests r where r.ministry_id = m.id and r.user_id = ? and r.status = 'PENDING') then 'PENDING' end "
                        + "from ministries m left join users u on u.id = m.leader_id where m.status = 'ACTIVE' order by m.name",
                (rs, i) -> new DepartmentRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getString(6)), me(), me()));
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ApiResponse<MyRequest> request(@Valid @RequestBody RequestForm f) {
        List<String[]> m = jdbc.query("select name, status, leader_id from ministries where id = ?", (rs, i) -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3)}, f.ministryId());
        if (m.isEmpty()) throw new NotFoundException("Department not found");
        if (!"ACTIVE".equals(m.get(0)[1])) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MINISTRY_INACTIVE", "This department is not taking members");
        if (jdbc.queryForObject("select count(*) from ministry_members where ministry_id = ? and user_id = ? and left_on is null", Long.class, f.ministryId(), me()) > 0)
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_MEMBER", "You are already a member of this department");
        if (jdbc.queryForObject("select count(*) from ministry_join_requests where ministry_id = ? and user_id = ? and status = 'PENDING'", Long.class, f.ministryId(), me()) > 0)
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_REQUESTED", "You already asked to join this department");
        UUID id = UUID.randomUUID();
        String msg = f.message() == null || f.message().isBlank() ? null : f.message().trim();
        jdbc.update("insert into ministry_join_requests (id, ministry_id, user_id, message) values (?,?,?,?)", id, f.ministryId(), me(), msg);
        audit.record("JOIN_REQUESTED", "Ministry", f.ministryId(), null);
        String who = jdbc.queryForObject("select first_name || ' ' || last_name from users where id = ?", String.class, me());
        String title = "Request to join " + m.get(0)[0];
        if (m.get(0)[2] != null) notifier.toUser(UUID.fromString(m.get(0)[2]), me(), "JOIN_REQUEST", title, who + (msg == null ? "" : ": " + msg), "MINISTRY", f.ministryId());
        else notifier.toPermission("MINISTRY_MANAGE", me(), "JOIN_REQUEST", title, who, "MINISTRY", f.ministryId());
        return ApiResponse.ok(mine(id));
    }

    @GetMapping("/requests/mine")
    @Transactional(readOnly = true)
    public ApiResponse<List<MyRequest>> myRequests() {
        return ApiResponse.ok(jdbc.query(MINE + " where r.user_id = ? order by r.created_at desc limit 50", this::myRow, me()));
    }

    @PostMapping("/requests/{id}/cancel")
    @Transactional
    public ApiResponse<MyRequest> cancel(@PathVariable UUID id) {
        int n = jdbc.update("update ministry_join_requests set status = 'CANCELLED', decided_at = ? where id = ? and user_id = ? and status = 'PENDING'", Timestamp.from(Instant.now()), id, me());
        if (n == 0) throw new NotFoundException("Request not found");
        audit.record("JOIN_CANCELLED", "MinistryJoinRequest", id, null);
        return ApiResponse.ok(mine(id));
    }

    /** Pending requests for departments the caller leads (everything for administrators). Empty for everyone else. */
    @GetMapping("/requests/incoming")
    @Transactional(readOnly = true)
    public ApiResponse<PageResponse<IncomingRequest>> incoming(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        int s = Math.min(Math.max(size, 1), 100), p = Math.max(page, 0);
        String scope = managesAll() ? "" : " and m.leader_id = ?";
        List<Object> args = new ArrayList<>();
        if (!managesAll()) args.add(me());
        long total = jdbc.queryForObject("select count(*) from ministry_join_requests r join ministries m on m.id = r.ministry_id where r.status = 'PENDING'" + scope, Long.class, args.toArray());
        args.add(s); args.add(p * s);
        List<IncomingRequest> rows = jdbc.query("select r.id, m.id, m.name, u.first_name || ' ' || u.last_name, u.email, r.message, r.created_at from ministry_join_requests r "
                        + "join ministries m on m.id = r.ministry_id join users u on u.id = r.user_id where r.status = 'PENDING'" + scope + " order by r.created_at limit ? offset ?",
                (rs, i) -> new IncomingRequest(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant()),
                args.toArray());
        return ApiResponse.ok(new PageResponse<>(rows, p, s, total, (int) Math.ceil(total / (double) s)));
    }

    @PostMapping("/requests/{id}/decision")
    @Transactional
    public ApiResponse<Void> decide(@PathVariable UUID id, @Valid @RequestBody DecisionForm f) {
        List<Object[]> r = jdbc.query("select r.ministry_id, r.user_id, m.name, m.leader_id from ministry_join_requests r join ministries m on m.id = r.ministry_id where r.id = ? and r.status = 'PENDING'",
                (rs, i) -> new Object[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class)}, id);
        if (r.isEmpty()) throw new NotFoundException("Request not found");
        UUID ministryId = (UUID) r.get(0)[0], person = (UUID) r.get(0)[1]; String name = (String) r.get(0)[2]; UUID leader = (UUID) r.get(0)[3];
        if (!managesAll() && !me().equals(leader)) throw new NotFoundException("Request not found"); // hides the request from other people
        boolean approve = "APPROVE".equals(f.decision());
        String note = f.note() == null || f.note().isBlank() ? null : f.note().trim();
        if (!approve && note == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "REASON_REQUIRED", "Give a short reason for declining");
        if (approve) memberService.add(ministryId, new AddMember(person, null));
        jdbc.update("update ministry_join_requests set status = ?, decided_by = ?, decided_at = ?, decision_note = ? where id = ?",
                approve ? "APPROVED" : "DECLINED", me(), Timestamp.from(Instant.now()), note, id);
        audit.record(approve ? "JOIN_APPROVED" : "JOIN_DECLINED", "Ministry", ministryId, "user=" + person);
        notifier.toUser(person, me(), "JOIN_DECIDED", approve ? "Welcome to " + name : "Your request to join " + name + " was declined",
                approve ? "You are now a member. Open the department to see what is planned." : note, "MINISTRY", ministryId);
        return ApiResponse.ok(null);
    }

    private static final String MINE = "select r.id, r.ministry_id, m.name, r.status, r.message, r.decision_note, r.created_at, r.decided_at "
            + "from ministry_join_requests r join ministries m on m.id = r.ministry_id";

    private MyRequest myRow(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        Timestamp d = rs.getTimestamp(8);
        return new MyRequest(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getTimestamp(7).toInstant(), d == null ? null : d.toInstant());
    }

    private MyRequest mine(UUID id) { return jdbc.query(MINE + " where r.id = ?", this::myRow, id).get(0); }
}
