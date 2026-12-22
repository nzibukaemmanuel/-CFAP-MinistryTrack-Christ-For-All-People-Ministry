package com.cfap.ministrytrack.membership;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.security.SecurityUtils;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A person's own departments and attendance. Strictly "me": there is no way to ask for anyone else's. */
@RestController
@RequestMapping("/api/v1/membership")
@PreAuthorize("isAuthenticated()")
@Tag(name = "Membership (self-service)")
public class MyParticipationController {
    public record DepartmentMembership(UUID ministryId, String name, String role, LocalDate joinedOn) { }
    public record AttendanceRow(UUID activityId, String activity, String department, LocalDate date, boolean present) { }
    public record Participation(List<DepartmentMembership> departments, long sessionsAttended, long sessionsRecorded, List<AttendanceRow> recent) { }

    private final JdbcTemplate jdbc;

    public MyParticipationController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping("/me")
    @Transactional(readOnly = true)
    public ApiResponse<Participation> me() {
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        List<DepartmentMembership> depts = jdbc.query("select m.id, m.name, mm.member_role, mm.joined_on from ministry_members mm join ministries m on m.id = mm.ministry_id "
                + "where mm.user_id = ? and mm.left_on is null order by m.name",
                (rs, i) -> new DepartmentMembership(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class)), me);
        String from = "from attendance_records r join attendance_sessions s on s.id = r.session_id join activities a on a.id = s.activity_id join ministries m on m.id = a.ministry_id "
                + "where r.user_id = ? and s.voided_at is null";
        long recorded = jdbc.queryForObject("select count(*) " + from, Long.class, me);
        long attended = jdbc.queryForObject("select count(*) " + from + " and r.present = true", Long.class, me);
        List<AttendanceRow> recent = jdbc.query("select a.id, a.title, m.name, s.session_date, r.present " + from + " order by s.session_date desc, r.recorded_at desc limit 20",
                (rs, i) -> new AttendanceRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getBoolean(5)), me);
        return ApiResponse.ok(new Participation(depts, attended, recorded, recent));
    }
}
