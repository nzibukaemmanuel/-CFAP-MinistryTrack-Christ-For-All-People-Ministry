package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.activities.ActivityDtos.*;
import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.members.MinistryMember;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import com.cfap.ministrytrack.ministries.MinistryRepository;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Activity planning and the approval / execution lifecycle.
 * DRAFT -> SUBMITTED -> APPROVED -> IN_PROGRESS <-> DELAYED -> COMPLETED, with CANCELLED reachable from any open state.
 * A rejected or revision-requested submission returns to DRAFT with the reviewer's comments. Nothing is ever deleted.
 */
@Service
public class ActivityService {
    private static final Set<Activity.Status> LIVE = EnumSet.of(Activity.Status.SUBMITTED, Activity.Status.APPROVED,
            Activity.Status.IN_PROGRESS, Activity.Status.DELAYED);
    private static final Set<Activity.Status> CLOSED = EnumSet.of(Activity.Status.COMPLETED, Activity.Status.CANCELLED);

    private final ActivityRepository activities;
    private final ActivityCategoryRepository categories;
    private final ActivityAssignmentRepository assignments;
    private final ActivityTaskRepository tasks;
    private final ActivityProgressRepository progress;
    private final ActivityApprovalRepository approvals;
    private final MinistryRepository ministries;
    private final UserRepository users;
    private final MinistryAccess ministryAccess;
    private final ActivityAccess access;
    private final AuditService audit;
    private final com.cfap.ministrytrack.notifications.Notifier notifier;
    private final com.cfap.ministrytrack.settings.SettingsService settings;

    public ActivityService(ActivityRepository activities, ActivityCategoryRepository categories, ActivityAssignmentRepository assignments,
                           ActivityTaskRepository tasks, ActivityProgressRepository progress, ActivityApprovalRepository approvals,
                           MinistryRepository ministries, UserRepository users, MinistryAccess ministryAccess, ActivityAccess access,
                           AuditService audit, com.cfap.ministrytrack.notifications.Notifier notifier,
                           com.cfap.ministrytrack.settings.SettingsService settings) {
        this.notifier = notifier; this.settings = settings;
        this.activities = activities; this.categories = categories; this.assignments = assignments; this.tasks = tasks;
        this.progress = progress; this.approvals = approvals; this.ministries = ministries; this.users = users;
        this.ministryAccess = ministryAccess; this.access = access; this.audit = audit;
    }

    // ---- queries -------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<CategoryDto> categories() {
        return categories.findAllByOrderByNameAsc().stream().map(c -> new CategoryDto(c.getId(), c.getName(), c.isActive())).toList();
    }

    @Transactional(readOnly = true)
    public Page<Summary> search(String q, UUID ministryId, String status, Instant from, Instant to, boolean mine, Pageable pageable) {
        Page<Activity> page = activities.findAll(filter(q, ministryId, status, from, to, mine), pageable);
        return page.map(ActivityService::summary);
    }

    @Transactional(readOnly = true)
    public List<CalendarEvent> calendar(Instant from, Instant to, UUID ministryId) {
        if (from == null || to == null || !to.isAfter(from)) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RANGE", "Provide a valid from/to range");
        if (java.time.Duration.between(from, to).toDays() > 400) throw new ApiException(HttpStatus.BAD_REQUEST, "RANGE_TOO_LARGE", "The range is too large");
        var page = activities.findAll(filter(null, ministryId, null, from, to, false), PageRequest.of(0, 500, Sort.by("startAt").and(Sort.by("id"))));
        return page.getContent().stream().map(a -> new CalendarEvent(a.getId(), a.getTitle(), a.getMinistry().getId(), a.getMinistry().getName(),
                a.getStartAt(), a.getEndAt(), a.getLocation(), a.getStatus().name(), a.getPriority().name())).toList();
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) { return detail(visible(id)); }

    // ---- planning ------------------------------------------------------------------------------------------------

    @Transactional
    public Detail create(ActivityForm f) {
        Ministry m = ministries.findById(f.ministryId()).orElseThrow(() -> new NotFoundException("Department not found"));
        if (!ministryAccess.canView(m)) throw new NotFoundException("Department not found");
        if (!SecurityUtils.hasAuthority("ACTIVITY_PLAN") || !ministryAccess.isLeader(m)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the department leader can plan activities for this department");
        }
        if (!m.isActive()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MINISTRY_INACTIVE", "Activities cannot be planned for an inactive department");
        User me = currentUser();
        Activity a = new Activity(m, category(f.categoryId()), me, me);
        a.setRequiresApproval(settings.flag("approval.default_requires_church_approval", true)); // fixed at creation: later changes never re-route existing activities
        apply(a, f);
        activities.save(a);
        log(a, ActivityProgress.Type.STATUS_CHANGE, null, Activity.Status.DRAFT, null, "Activity created");
        audit.record("ACTIVITY_CREATED", "ACTIVITY", a.getId(), a.getTitle());
        return detail(a);
    }

    @Transactional
    public Detail update(UUID id, ActivityForm f) {
        Activity a = visible(id);
        requirePlanner(a);
        if (a.getStatus() != Activity.Status.DRAFT) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_EDITABLE", "Only draft activities can be edited; use a change request for approved ones");
        }
        if (!a.getMinistry().getId().equals(f.ministryId())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MINISTRY_FIXED", "An activity cannot move to another department");
        a.setCategory(category(f.categoryId()));
        apply(a, f);
        audit.record("ACTIVITY_UPDATED", "ACTIVITY", a.getId(), a.getTitle());
        return detail(a);
    }

    // ---- workflow ------------------------------------------------------------------------------------------------

    @Transactional
    public Detail transition(UUID id, Transition t) {
        Activity a = visible(id);
        Activity.Status from = a.getStatus();
        String reason = t.reason() == null || t.reason().isBlank() ? null : t.reason().trim();
        switch (t.action()) {
            case SUBMIT -> {
                requirePlanner(a);
                expect(a, Activity.Status.DRAFT);
                if (!a.getMinistry().isActive()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MINISTRY_INACTIVE", "The department is inactive");
                if (!a.getStartAt().isAfter(Instant.now())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "START_IN_PAST", "Move the start date to the future before submitting");
                a.setStatus(a.isRequiresApproval() ? Activity.Status.SUBMITTED : Activity.Status.APPROVED);
                a.setStatusReason(null);
                if (a.getStatus() == Activity.Status.SUBMITTED) {
                    notifier.toPermission("ACTIVITY_APPROVE", SecurityUtils.currentUserId().orElse(null), "ACTIVITY_SUBMITTED", "Activity awaiting approval",
                            a.getTitle() + " (" + a.getMinistry().getName() + ") was submitted for approval.", "ACTIVITY", a.getId());
                }
            }
            case START -> { requireExecutor(a); expect(a, Activity.Status.APPROVED); a.setStatus(Activity.Status.IN_PROGRESS); }
            case DELAY -> {
                requireExecutor(a);
                if (from != Activity.Status.APPROVED && from != Activity.Status.IN_PROGRESS) illegal(a, "delayed");
                a.setStatus(Activity.Status.DELAYED);
                a.setStatusReason(need(reason, "A reason is required to mark an activity as delayed"));
            }
            case RESUME -> { requireExecutor(a); expect(a, Activity.Status.DELAYED); a.setStatus(Activity.Status.IN_PROGRESS); a.setStatusReason(null); }
            case COMPLETE -> {
                requireExecutor(a);
                expect(a, Activity.Status.IN_PROGRESS);
                a.setCompletionSummary(need(reason, "A completion summary is required"));
                a.setStatus(Activity.Status.COMPLETED);
                a.setProgressPercent(100);
                a.setCompletedAt(Instant.now());
            }
            case CANCEL -> {
                if (!access.isPlanner(a) && !access.isApprover()) throw denied();
                if (CLOSED.contains(from)) illegal(a, "cancelled");
                a.setStatus(Activity.Status.CANCELLED);
                a.setCancellationReason(need(reason, "A reason is required to cancel an activity"));
            }
        }
        log(a, ActivityProgress.Type.STATUS_CHANGE, from, a.getStatus(), t.action() == Transition.Action.COMPLETE ? 100 : null, reason);
        audit.record("ACTIVITY_" + t.action(), "ACTIVITY", a.getId(), from + " -> " + a.getStatus());
        return detail(a);
    }

    @Transactional
    public Detail decide(UUID id, Decision d) {
        Activity a = visible(id);
        if (!access.isApprover()) throw denied();
        expect(a, Activity.Status.SUBMITTED);
        User me = currentUser();
        if (a.getCreatedBy().getId().equals(me.getId())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SELF_APPROVAL", "You cannot decide on an activity you created");
        }
        String comments = d.comments() == null || d.comments().isBlank() ? null : d.comments().trim();
        if (d.decision() != ActivityApproval.Decision.APPROVED && comments == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMENTS_REQUIRED", "Explain why the activity is not approved");
        }
        Activity.Status from = a.getStatus();
        approvals.save(new ActivityApproval(a, d.decision(), comments, me));
        if (d.decision() == ActivityApproval.Decision.APPROVED) { a.setStatus(Activity.Status.APPROVED); a.setStatusReason(null); }
        else { a.setStatus(Activity.Status.DRAFT); a.setStatusReason(comments); } // back to the planner for changes
        log(a, ActivityProgress.Type.STATUS_CHANGE, from, a.getStatus(), null, d.decision() + (comments == null ? "" : ": " + comments));
        audit.record("ACTIVITY_" + d.decision(), "ACTIVITY", a.getId(), comments);
        notifier.toUser(a.getCreatedBy().getId(), me.getId(), "ACTIVITY_DECIDED", d.decision() == ActivityApproval.Decision.APPROVED ? "Activity approved" : "Activity returned",
                a.getTitle() + (comments == null ? "" : ": " + comments), "ACTIVITY", a.getId());
        if (d.decision() == ActivityApproval.Decision.APPROVED) {
            notifier.toMinistryMembers(a.getMinistry().getId(), me.getId(), a.getCreatedBy().getId(), "ACTIVITY_PLANNED", "New activity in your department", a.getTitle(), "ACTIVITY", a.getId());
        }
        return detail(a);
    }

    // ---- shared helpers (also used by ActivityWorkService) ---------------------------------------------------------

    /** Loads an activity the caller may view; otherwise 404 so its existence is not disclosed. */
    @Transactional(readOnly = true)
    public Activity visible(UUID id) {
        Activity a = activities.findById(id).orElseThrow(() -> new NotFoundException("Activity not found"));
        if (!access.canView(a)) throw new NotFoundException("Activity not found");
        return a;
    }

    public void log(Activity a, ActivityProgress.Type type, Activity.Status from, Activity.Status to, Integer pct, String note) {
        progress.save(new ActivityProgress(a, type, from, to, pct, note, currentUser()));
    }

    public User currentUser() { return users.getReferenceById(SecurityUtils.currentUserId().orElseThrow()); }

    public Detail detail(Activity a) {
        List<Conflict> conflicts = LIVE.contains(a.getStatus()) || a.getStatus() == Activity.Status.DRAFT ? conflicts(a) : List.of();
        return new Detail(summary(a), a.getCategory().getId(), a.getDescription(), a.getExpectedOutcomes(), a.getTargetAudience(),
                a.getPlanLevel().name(), a.getExpectedAttendance(), a.getEstimatedBudget(), a.getRequiredResources(), a.getStatusReason(),
                a.getCompletionSummary(), a.getCompletedAt(), a.getCancellationReason(), person(a.getCreatedBy()), a.getCreatedAt(),
                capabilities(a),
                assignments.findActive(a.getId()).stream().map(x -> new AssignmentDto(x.getId(), person(x.getUser()), x.getRole().name(), x.getAssignedAt())).toList(),
                tasks.findByActivityIdOrderByCreatedAtAsc(a.getId()).stream().map(ActivityService::task).toList(),
                progress.findByActivityIdOrderByChangedAtDesc(a.getId()).stream().map(p -> new ProgressDto(p.getId(), p.getEntryType().name(),
                        name(p.getFromStatus()), name(p.getToStatus()), p.getProgressPercent(), p.getNote(), person(p.getChangedBy()), p.getChangedAt())).toList(),
                approvals.findByActivityIdOrderByDecidedAtDesc(a.getId()).stream().map(p -> new ApprovalDto(p.getId(), p.getDecision().name(),
                        p.getComments(), person(p.getDecidedBy()), p.getDecidedAt())).toList(),
                conflicts,
                a.getObjectives().stream().map(o -> new com.cfap.ministrytrack.objectives.ObjectiveDtos.Ref(o.getId(), o.getTitle()))
                        .sorted(java.util.Comparator.comparing(com.cfap.ministrytrack.objectives.ObjectiveDtos.Ref::title)).toList());
    }

    public Capabilities capabilities(Activity a) {
        Activity.Status s = a.getStatus();
        boolean planner = access.isPlanner(a);
        boolean exec = access.canExecute(a);
        boolean open = !CLOSED.contains(s);
        boolean sameUser = a.getCreatedBy().getId().equals(SecurityUtils.currentUserId().orElse(null));
        return new Capabilities(planner && s == Activity.Status.DRAFT, planner && s == Activity.Status.DRAFT,
                access.isApprover() && s == Activity.Status.SUBMITTED && !sameUser,
                exec && s == Activity.Status.APPROVED, exec && (s == Activity.Status.APPROVED || s == Activity.Status.IN_PROGRESS),
                exec && s == Activity.Status.DELAYED, exec && s == Activity.Status.IN_PROGRESS,
                (planner || access.isApprover()) && open,
                exec && (s == Activity.Status.IN_PROGRESS || s == Activity.Status.DELAYED || s == Activity.Status.APPROVED),
                planner && open, exec && open);
    }

    // ---- internals -----------------------------------------------------------------------------------------------

    private List<Conflict> conflicts(Activity a) {
        String loc = a.getLocation() == null ? "" : a.getLocation();
        return activities.findOverlapping(a.getId(), LIVE, a.getStartAt(), a.getEndAt(), loc, a.getOwner().getId()).stream()
                .filter(access::canView)
                .map(o -> new Conflict(o.getId(), o.getTitle(), o.getMinistry().getName(), o.getStartAt(), o.getEndAt(),
                        !loc.isEmpty() && loc.equalsIgnoreCase(o.getLocation()) ? "LOCATION" : "OWNER"))
                .toList();
    }

    private Specification<Activity> filter(String q, UUID ministryId, String status, Instant from, Instant to, boolean mine) {
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        boolean all = ministryAccess.viewAll();
        Activity.Status st = parseStatus(status);
        return (root, query, cb) -> {
            var p = new ArrayList<Predicate>();
            // Visibility rule, mirrored in ActivityAccess.canView.
            Subquery<UUID> led = query.subquery(UUID.class);
            Root<Ministry> lm = led.from(Ministry.class);
            led.select(lm.get("id")).where(cb.equal(lm.get("leader").get("id"), me));
            Subquery<UUID> mem = query.subquery(UUID.class);
            Root<MinistryMember> mm = mem.from(MinistryMember.class);
            mem.select(mm.get("ministry").get("id")).where(cb.equal(mm.get("user").get("id"), me), cb.isNull(mm.get("leftOn")));
            Subquery<UUID> asg = query.subquery(UUID.class);
            Root<ActivityAssignment> aa = asg.from(ActivityAssignment.class);
            asg.select(aa.get("activity").get("id")).where(cb.equal(aa.get("user").get("id"), me), cb.isNull(aa.get("removedAt")));
            Predicate published = root.get("status").in(ActivityAccess.PUBLISHED);
            var vis = new ArrayList<Predicate>();
            vis.add(cb.equal(root.get("createdBy").get("id"), me));
            vis.add(root.get("ministry").get("id").in(led));
            if (all) vis.add(cb.notEqual(root.get("status"), Activity.Status.DRAFT));
            vis.add(cb.and(published, cb.or(root.get("ministry").get("id").in(mem), root.get("id").in(asg))));
            p.add(cb.or(vis.toArray(new Predicate[0])));
            if (mine) p.add(cb.or(root.get("id").in(asg), cb.equal(root.get("owner").get("id"), me)));
            if (q != null && !q.isBlank()) p.add(cb.like(cb.lower(root.get("title")), "%" + q.trim().toLowerCase() + "%"));
            if (ministryId != null) p.add(cb.equal(root.get("ministry").get("id"), ministryId));
            if (st != null) p.add(cb.equal(root.get("status"), st));
            if (from != null) p.add(cb.greaterThan(root.get("endAt"), from));
            if (to != null) p.add(cb.lessThan(root.get("startAt"), to));
            return cb.and(p.toArray(new Predicate[0]));
        };
    }

    private void apply(Activity a, ActivityForm f) {
        if (f.endAt().isBefore(f.startAt())) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_SCHEDULE", "The end must not be before the start");
        a.setTitle(f.title().trim());
        a.setDescription(blank(f.description()));
        a.setExpectedOutcomes(blank(f.expectedOutcomes()));
        a.setTargetAudience(blank(f.targetAudience()));
        a.setPlanLevel(f.planLevel() == null ? Activity.PlanLevel.MONTHLY : f.planLevel());
        a.setStartAt(f.startAt());
        a.setEndAt(f.endAt());
        a.setLocation(blank(f.location()));
        a.setExpectedAttendance(f.expectedAttendance());
        a.setEstimatedBudget(f.estimatedBudget() == null ? BigDecimal.ZERO : f.estimatedBudget());
        a.setRequiredResources(blank(f.requiredResources()));
        a.setPriority(f.priority() == null ? Activity.Priority.MEDIUM : f.priority());
    }

    private ActivityCategory category(UUID id) {
        ActivityCategory c = categories.findById(id).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_CATEGORY", "Activity category not found"));
        if (!c.isActive()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CATEGORY_INACTIVE", "This category is no longer available");
        return c;
    }

    private void requirePlanner(Activity a) { if (!access.isPlanner(a)) throw denied(); }
    private void requireExecutor(Activity a) { if (!access.canExecute(a)) throw denied(); }
    private static ApiException denied() { return new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You are not allowed to do this on this activity"); }

    private static void expect(Activity a, Activity.Status s) { if (a.getStatus() != s) illegal(a, "moved from this state"); }
    private static void illegal(Activity a, String what) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ILLEGAL_TRANSITION", "An activity that is " + a.getStatus() + " cannot be " + what);
    }
    private static String need(String v, String msg) {
        if (v == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "REASON_REQUIRED", msg);
        return v;
    }

    private static Activity.Status parseStatus(String s) {
        if (s == null || s.isBlank()) return null;
        try { return Activity.Status.valueOf(s.trim().toUpperCase()); }
        catch (IllegalArgumentException e) { throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS", "Unknown activity status"); }
    }

    static Summary summary(Activity a) {
        return new Summary(a.getId(), a.getMinistry().getId(), a.getMinistry().getName(), a.getTitle(), a.getCategory().getName(),
                a.getStatus().name(), a.getPriority().name(), a.getStartAt(), a.getEndAt(), a.getLocation(), person(a.getOwner()),
                a.getProgressPercent(), a.isRequiresApproval());
    }

    static TaskDto task(ActivityTask t) {
        return new TaskDto(t.getId(), t.getTitle(), t.getDescription(), t.getAssignee() == null ? null : person(t.getAssignee()),
                t.getDueDate(), t.getStatus().name(), t.getCompletedAt());
    }

    static PersonRef person(User u) { return new PersonRef(u.getId(), u.getFirstName() + " " + u.getLastName()); }
    private static String name(Enum<?> e) { return e == null ? null : e.name(); }
    static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
