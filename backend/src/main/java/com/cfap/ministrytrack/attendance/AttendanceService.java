package com.cfap.ministrytrack.attendance;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.activities.ActivityAccess;
import com.cfap.ministrytrack.activities.ActivityAssignmentRepository;
import com.cfap.ministrytrack.activities.ActivityRepository;
import com.cfap.ministrytrack.attendance.AttendanceDtos.*;
import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.members.MinistryMemberRepository;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import com.cfap.ministrytrack.ministries.MinistryRepository;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Attendance, feedback and participation. Sessions record aggregate counts (and optionally named attendees, which only
 * individual-data viewers can read). A mistaken session is voided with a reason, never deleted, and is excluded from statistics.
 */
@Service
public class AttendanceService {
    private static final Set<Activity.Status> RUNNABLE = EnumSet.of(Activity.Status.IN_PROGRESS, Activity.Status.DELAYED, Activity.Status.COMPLETED);
    private static final Set<Activity.Status> OPEN_FOR_INTEREST = EnumSet.of(Activity.Status.APPROVED, Activity.Status.IN_PROGRESS, Activity.Status.DELAYED);

    private final AttendanceSessionRepository sessions;
    private final AttendanceRecordRepository records;
    private final ActivityFeedbackRepository feedback;
    private final ActivityRepository activities;
    private final MinistryRepository ministries;
    private final MinistryMemberRepository members;
    private final ActivityAssignmentRepository assignments;
    private final UserRepository users;
    private final ActivityAccess activityAccess;
    private final MinistryAccess ministryAccess;
    private final AttendanceAccess access;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public AttendanceService(AttendanceSessionRepository sessions, AttendanceRecordRepository records, ActivityFeedbackRepository feedback,
                             ActivityRepository activities, MinistryRepository ministries, MinistryMemberRepository members,
                             ActivityAssignmentRepository assignments, UserRepository users, ActivityAccess activityAccess,
                             MinistryAccess ministryAccess, AttendanceAccess access, AuditService audit, JdbcTemplate jdbc) {
        this.sessions = sessions; this.records = records; this.feedback = feedback; this.activities = activities; this.ministries = ministries;
        this.members = members; this.assignments = assignments; this.users = users; this.activityAccess = activityAccess;
        this.ministryAccess = ministryAccess; this.access = access; this.audit = audit; this.jdbc = jdbc;
    }

    // ---- attendance ----------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public AttendanceSummary summary(UUID activityId) {
        Activity a = aggregateViewable(activityId);
        List<AttendanceSession> all = sessions.findForActivity(a.getId());
        Map<UUID, Integer> present = presentCounts(all);
        List<SessionDto> rows = all.stream().map(s -> dto(a, s, present.getOrDefault(s.getId(), 0))).toList();
        List<SessionDto> live = rows.stream().filter(r -> !r.voided()).toList();
        int total = live.stream().mapToInt(SessionDto::total).sum();
        return new AttendanceSummary(a.getId(), a.getTitle(), rows, live.size(), total, live.isEmpty() ? 0 : round(total / (double) live.size()),
                live.stream().mapToInt(SessionDto::firstTimers).sum(), access.isRecorder(a) && RUNNABLE.contains(a.getStatus()), access.canViewIndividual(a));
    }

    @Transactional
    public SessionDto record(UUID activityId, SessionForm f) {
        Activity a = aggregateViewable(activityId);
        if (!access.isRecorder(a)) throw denied();
        if (!RUNNABLE.contains(a.getStatus())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVITY_NOT_STARTED", "Attendance can only be recorded once the activity is running or completed");
        }
        List<RecordForm> named = f.records() == null ? List.of() : f.records();
        Set<UUID> seen = new HashSet<>();
        for (RecordForm r : named) {
            if (r.userId() == null && (r.participantName() == null || r.participantName().isBlank())) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ATTENDEE_IDENTITY", "Each named attendee needs a member or a name");
            }
            if (r.userId() != null) {
                if (!seen.add(r.userId())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "DUPLICATE_ATTENDEE", "A member appears twice in the list");
                if (!members.existsByMinistryIdAndUserIdAndLeftOnIsNull(a.getMinistry().getId(), r.userId())) {
                    throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_A_MEMBER", "Only active department members can be recorded by account; add others by name");
                }
            }
        }
        int namedPresent = (int) named.stream().filter(AttendanceService::isPresent).count();
        if (f.aggregateCount() == null && named.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ATTENDANCE_EMPTY", "Enter a head count or list the attendees");
        }
        int total = f.aggregateCount() != null ? f.aggregateCount() : namedPresent;
        if (f.aggregateCount() != null && namedPresent > f.aggregateCount()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COUNT_EXCEEDS_TOTAL", "More named attendees are present than the head count");
        }
        if (v(f.visitorCount()) > total || v(f.firstTimerCount()) > total || v(f.volunteerCount()) > total) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COUNT_EXCEEDS_TOTAL", "Visitors, first-timers and volunteers cannot exceed the total attendance");
        }
        AttendanceSession s = new AttendanceSession(a, currentUser());
        s.setSessionDate(f.sessionDate()); s.setTitle(blank(f.title())); s.setAggregateCount(f.aggregateCount());
        s.setVisitorCount(v(f.visitorCount())); s.setFirstTimerCount(v(f.firstTimerCount())); s.setVolunteerCount(v(f.volunteerCount())); s.setNotes(blank(f.notes()));
        sessions.save(s);
        Map<UUID, User> byId = users.findAllById(seen).stream().collect(Collectors.toMap(User::getId, u -> u));
        for (RecordForm r : named) {
            User u = r.userId() == null ? null : byId.get(r.userId());
            records.save(new AttendanceRecord(s, u, u == null ? r.participantName().trim() : null, r.category(), Boolean.TRUE.equals(r.firstTime()), isPresent(r)));
        }
        audit.record("ATTENDANCE_RECORDED", "ATTENDANCE_SESSION", s.getId(), a.getTitle() + " on " + s.getSessionDate() + ": " + total);
        return dto(a, s, namedPresent);
    }

    @Transactional
    public List<RecordDto> named(UUID sessionId) {
        AttendanceSession s = sessions.findById(sessionId).orElseThrow(() -> new NotFoundException("Session not found"));
        Activity a = aggregateViewable(s.getActivity().getId());
        if (!access.canViewIndividual(a)) throw denied();
        audit.record("ATTENDANCE_INDIVIDUAL_VIEWED", "ATTENDANCE_SESSION", s.getId(), a.getTitle() + " on " + s.getSessionDate());
        return records.findForSession(s.getId()).stream().map(r -> new RecordDto(r.getId(), r.getUser() == null ? null : r.getUser().getId(),
                r.getUser() == null ? r.getParticipantName() : name(r.getUser()), r.getParticipantCategory().name(), r.isFirstTime(), r.isPresent())).toList();
    }

    @Transactional
    public SessionDto voidSession(UUID sessionId, VoidRequest r) {
        AttendanceSession s = sessions.findById(sessionId).orElseThrow(() -> new NotFoundException("Session not found"));
        Activity a = aggregateViewable(s.getActivity().getId());
        if (!access.canVoid(a, s)) {
            if (s.isVoided()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ALREADY_VOIDED", "This session is already voided");
            throw denied();
        }
        s.voidIt(currentUser(), r.reason().trim());
        audit.record("ATTENDANCE_VOIDED", "ATTENDANCE_SESSION", s.getId(), a.getTitle() + ": " + s.getVoidReason());
        return dto(a, s, presentCounts(List.of(s)).getOrDefault(s.getId(), 0));
    }

    // ---- feedback and interest -----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Engagement engagement(UUID activityId) {
        Activity a = activities.findById(activityId).orElseThrow(() -> new NotFoundException("Activity not found"));
        if (!activityAccess.canView(a)) throw new NotFoundException("Activity not found");
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        boolean stats = access.canViewAggregate(a);
        ActivityFeedback mine = feedback.findByActivityIdAndUserId(a.getId(), me).orElse(null);
        List<ActivityFeedback> all = stats ? feedback.findByActivityIdOrderByCreatedAtDesc(a.getId()) : List.of();
        int[] dist = new int[5];
        all.forEach(f -> dist[f.getRating() - 1]++);
        Double avg = all.isEmpty() ? null : round(all.stream().mapToInt(ActivityFeedback::getRating).average().orElse(0));
        List<String> comments = all.stream().map(ActivityFeedback::getComments).filter(c -> c != null && !c.isBlank()).toList();
        return new Engagement(interested(a.getId(), me), stats ? interestCount(a.getId()) : null, OPEN_FOR_INTEREST.contains(a.getStatus()), canGiveFeedback(a, me),
                mine == null ? null : new FeedbackDto(mine.getRating(), mine.getComments()), stats ? all.size() : null, avg, stats ? dist : null, stats ? comments : null);
    }

    @Transactional
    public Engagement giveFeedback(UUID activityId, FeedbackForm f) {
        Activity a = activities.findById(activityId).orElseThrow(() -> new NotFoundException("Activity not found"));
        if (!activityAccess.canView(a)) throw new NotFoundException("Activity not found");
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        if (a.getStatus() != Activity.Status.COMPLETED) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVITY_NOT_COMPLETED", "Feedback opens when the activity is completed");
        if (!canGiveFeedback(a, me)) throw denied();
        ActivityFeedback fb = feedback.findByActivityIdAndUserId(a.getId(), me).orElseGet(() -> new ActivityFeedback(a, currentUser()));
        fb.setRating(f.rating()); fb.setComments(blank(f.comments()));
        feedback.save(fb);
        audit.record("ACTIVITY_FEEDBACK_GIVEN", "ACTIVITY", a.getId(), a.getTitle());
        return engagement(activityId);
    }

    @Transactional
    public Engagement setInterest(UUID activityId, boolean interested) {
        Activity a = activities.findById(activityId).orElseThrow(() -> new NotFoundException("Activity not found"));
        if (!activityAccess.canView(a)) throw new NotFoundException("Activity not found");
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        if (interested) {
            if (!OPEN_FOR_INTEREST.contains(a.getStatus())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVITY_CLOSED", "Interest can only be registered for an upcoming or running activity");
            if (!interested(a.getId(), me)) jdbc.update("insert into activity_interests (activity_id, user_id) values (?, ?)", a.getId(), me);
        } else {
            jdbc.update("delete from activity_interests where activity_id = ? and user_id = ?", a.getId(), me);
        }
        return engagement(activityId);
    }

    // ---- participation -------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Participation participation(UUID ministryId) {
        Ministry m = ministries.findById(ministryId).orElseThrow(() -> new NotFoundException("Department not found"));
        if (!access.canViewAggregateMinistry(m)) throw denied();
        List<AttendanceSession> all = sessions.findActiveForMinistry(ministryId);
        Map<UUID, Integer> present = presentCounts(all);
        Map<String, int[]> months = new TreeMap<>(Comparator.reverseOrder());
        int total = 0, first = 0;
        for (AttendanceSession s : all) {
            int t = s.getAggregateCount() != null ? s.getAggregateCount() : present.getOrDefault(s.getId(), 0);
            total += t; first += s.getFirstTimerCount();
            int[] row = months.computeIfAbsent(s.getSessionDate().toString().substring(0, 7), k -> new int[3]);
            row[0]++; row[1] += t; row[2] += s.getFirstTimerCount();
        }
        boolean individual = access.canViewIndividualMinistry(m);
        List<MemberRow> memberRows = List.of();
        if (individual) {
            List<Object[]> counts = records.attendedByMember(ministryId);
            Map<UUID, User> names = users.findAllById(counts.stream().map(r -> (UUID) r[0]).toList()).stream().collect(Collectors.toMap(User::getId, u -> u));
            memberRows = counts.stream().map(r -> new MemberRow((UUID) r[0], name(names.get((UUID) r[0])), ((Number) r[1]).intValue())).toList();
        }
        Double rating = feedback.averageForMinistry(ministryId);
        return new Participation(m.getId(), m.getName(), all.size(), total, all.isEmpty() ? 0 : round(total / (double) all.size()), first,
                rating == null ? null : round(rating), months.entrySet().stream().map(e -> new MonthRow(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2])).toList(),
                memberRows, individual);
    }

    // ---- helpers -------------------------------------------------------------------------------------------------

    private static ApiException denied() { return new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You do not have access to this attendance information"); }

    private static int v(Integer n) { return n == null ? 0 : n; }

    private static boolean isPresent(RecordForm r) { return r.present() == null || r.present(); }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static double round(double v) { return Math.round(v * 10.0) / 10.0; }

    private static String name(User u) { return u == null ? "" : u.getFirstName() + " " + u.getLastName(); }

    private Activity aggregateViewable(UUID id) {
        Activity a = activities.findById(id).orElseThrow(() -> new NotFoundException("Activity not found"));
        if (!activityAccess.canView(a)) throw new NotFoundException("Activity not found");
        if (!access.canViewAggregate(a)) throw denied();
        return a;
    }

    private User currentUser() { return users.findById(SecurityUtils.currentUserId().orElseThrow()).orElseThrow(); }

    private Map<UUID, Integer> presentCounts(List<AttendanceSession> list) {
        Map<UUID, Integer> out = new HashMap<>();
        if (list.isEmpty()) return out;
        for (Object[] r : records.presentCounts(list.stream().map(AttendanceSession::getId).toList())) out.put((UUID) r[0], ((Number) r[1]).intValue());
        return out;
    }

    private boolean interested(UUID activityId, UUID userId) {
        Integer n = jdbc.queryForObject("select count(*) from activity_interests where activity_id = ? and user_id = ?", Integer.class, activityId, userId);
        return n != null && n > 0;
    }

    private int interestCount(UUID activityId) {
        Integer n = jdbc.queryForObject("select count(*) from activity_interests where activity_id = ?", Integer.class, activityId);
        return n == null ? 0 : n;
    }

    /** Completed activity, and the person belongs to the ministry or was assigned to the activity. */
    private boolean canGiveFeedback(Activity a, UUID me) {
        return a.getStatus() == Activity.Status.COMPLETED && SecurityUtils.hasAuthority("FEEDBACK_SUBMIT")
                && (ministryAccess.isMember(a.getMinistry().getId()) || assignments.existsByActivityIdAndUserIdAndRemovedAtIsNull(a.getId(), me));
    }

    private SessionDto dto(Activity a, AttendanceSession s, int namedPresent) {
        int total = s.getAggregateCount() != null ? s.getAggregateCount() : namedPresent;
        return new SessionDto(s.getId(), s.getSessionDate(), s.getTitle(), total, s.getAggregateCount(), namedPresent, s.getVisitorCount(), s.getFirstTimerCount(),
                s.getVolunteerCount(), s.getNotes(), new PersonRef(s.getRecordedBy().getId(), name(s.getRecordedBy())), s.getCreatedAt(), s.isVoided(), s.getVoidReason(), access.canVoid(a, s));
    }
}
