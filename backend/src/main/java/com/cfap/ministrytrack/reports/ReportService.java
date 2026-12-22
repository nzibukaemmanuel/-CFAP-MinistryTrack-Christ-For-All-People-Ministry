package com.cfap.ministrytrack.reports;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.activities.ActivityAccess;
import com.cfap.ministrytrack.activities.ActivityRepository;
import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import com.cfap.ministrytrack.reports.ReportDtos.*;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Activity reports and their review chain:
 * DRAFT -> SUBMITTED -> (ministry leader) UNDER_REVIEW -> (church reviewer) APPROVED, with RETURNED_FOR_REVISION possible at either step.
 * Approved reports are immutable; a correction is a new version that starts again as a draft.
 */
@Service
public class ReportService {
    private final ActivityReportRepository reports;
    private final ReportReviewRepository reviews;
    private final ActivityRepository activities;
    private final ActivityAccess activityAccess;
    private final ReportAccess access;
    private final UserRepository users;
    private final AuditService audit;
    private final com.cfap.ministrytrack.notifications.Notifier notifier;

    public ReportService(ActivityReportRepository reports, ReportReviewRepository reviews, ActivityRepository activities,
                         ActivityAccess activityAccess, ReportAccess access, UserRepository users, AuditService audit,
                         com.cfap.ministrytrack.notifications.Notifier notifier) {
        this.notifier = notifier;
        this.reports = reports; this.reviews = reviews; this.activities = activities; this.activityAccess = activityAccess;
        this.access = access; this.users = users; this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page<Summary> search(String status, UUID ministryId, UUID activityId, boolean needsMyReview, Pageable pageable) {
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        boolean church = SecurityUtils.hasAuthority("REPORT_CHURCH_VIEW");
        boolean churchReviewer = access.isChurchReviewer();
        ActivityReport.Status st = parse(status);
        return reports.findAll((root, query, cb) -> {
            var p = new ArrayList<Predicate>();
            var activity = root.get("activity");
            var leads = cb.equal(activity.get("ministry").get("leader").get("id"), me);
            var vis = new ArrayList<Predicate>();
            vis.add(cb.equal(root.get("submittedBy").get("id"), me));
            Predicate submitted = cb.notEqual(root.get("status"), ActivityReport.Status.DRAFT);
            vis.add(cb.and(submitted, leads));
            if (church) vis.add(submitted);
            p.add(cb.or(vis.toArray(new Predicate[0])));
            if (st != null) p.add(cb.equal(root.get("status"), st));
            if (ministryId != null) p.add(cb.equal(activity.get("ministry").get("id"), ministryId));
            if (activityId != null) p.add(cb.equal(activity.get("id"), activityId));
            if (needsMyReview) {
                var queue = new ArrayList<Predicate>();
                if (SecurityUtils.hasAuthority("REPORT_REVIEW")) queue.add(cb.and(cb.equal(root.get("status"), ActivityReport.Status.SUBMITTED), leads));
                if (churchReviewer) queue.add(cb.equal(root.get("status"), ActivityReport.Status.UNDER_REVIEW));
                p.add(queue.isEmpty() ? cb.disjunction() : cb.or(queue.toArray(new Predicate[0])));
                p.add(cb.notEqual(root.get("submittedBy").get("id"), me));
            }
            return cb.and(p.toArray(new Predicate[0]));
        }, pageable).map(ReportService::summary);
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) { return detail(visible(id)); }

    @Transactional(readOnly = true)
    public List<VersionRef> forActivity(UUID activityId) {
        Activity a = activities.findById(activityId).filter(activityAccess::canView).orElseThrow(() -> new NotFoundException("Activity not found"));
        return reports.findByActivityIdOrderByVersionNoDesc(a.getId()).stream().filter(access::canView).map(r -> new VersionRef(r.getId(), r.getVersionNo(), r.getStatus().name())).toList();
    }

    /** Starts version 1 for a completed activity, or a new version of an approved report. */
    @Transactional
    public Detail create(UUID activityId) {
        Activity a = activities.findById(activityId).filter(activityAccess::canView).orElseThrow(() -> new NotFoundException("Activity not found"));
        if (!access.canAuthor(a)) throw denied("Only a coordinator assigned to this activity can write its report");
        if (a.getStatus() != Activity.Status.COMPLETED) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVITY_NOT_COMPLETED", "A report can only be written once the activity is completed");
        User me = users.getReferenceById(SecurityUtils.currentUserId().orElseThrow());
        var latest = reports.findFirstByActivityIdOrderByVersionNoDesc(a.getId());
        ActivityReport r;
        if (latest.isEmpty()) {
            r = new ActivityReport(a, 1, me);
            r.setExecutedOn(a.getCompletedAt() == null ? null : a.getCompletedAt().atZone(ZoneOffset.UTC).toLocalDate());
            r.setLocation(a.getLocation());
            r.setExpectedOutcomes(a.getExpectedOutcomes());
        } else {
            ActivityReport prev = latest.get();
            if (prev.getStatus() != ActivityReport.Status.APPROVED) throw new ApiException(HttpStatus.CONFLICT, "REPORT_IN_PROGRESS", "There is already a report in progress for this activity");
            r = new ActivityReport(a, prev.getVersionNo() + 1, me); // a correction starts from the approved text
            r.setExecutedOn(prev.getExecutedOn()); r.setLocation(prev.getLocation()); r.setAttendeeCount(prev.getAttendeeCount());
            r.setAchievements(prev.getAchievements()); r.setExpectedOutcomes(prev.getExpectedOutcomes()); r.setActualOutcomes(prev.getActualOutcomes());
            r.setChallenges(prev.getChallenges()); r.setLessonsLearned(prev.getLessonsLearned()); r.setRecommendations(prev.getRecommendations());
            r.setActualExpenditure(prev.getActualExpenditure());
        }
        reports.save(r);
        audit.record("REPORT_CREATED", "REPORT", r.getId(), "v" + r.getVersionNo() + " of " + a.getTitle());
        return detail(r);
    }

    @Transactional
    public Detail update(UUID id, ReportForm f) {
        ActivityReport r = visible(id);
        requireEditable(r);
        r.setExecutedOn(f.executedOn());
        r.setLocation(blank(f.location()));
        r.setAttendeeCount(f.attendeeCount());
        r.setAchievements(blank(f.achievements()));
        r.setExpectedOutcomes(blank(f.expectedOutcomes()));
        r.setActualOutcomes(blank(f.actualOutcomes()));
        r.setChallenges(blank(f.challenges()));
        r.setLessonsLearned(blank(f.lessonsLearned()));
        r.setRecommendations(blank(f.recommendations()));
        r.setActualExpenditure(f.actualExpenditure());
        audit.record("REPORT_UPDATED", "REPORT", r.getId(), null);
        return detail(r);
    }

    @Transactional
    public Detail submit(UUID id) {
        ActivityReport r = visible(id);
        requireEditable(r);
        List<String> missing = new ArrayList<>();
        if (r.getExecutedOn() == null) missing.add("date executed");
        if (r.getAttendeeCount() == null) missing.add("attendance");
        if (r.getAchievements() == null) missing.add("achievements");
        if (r.getActualOutcomes() == null) missing.add("actual outcomes");
        if (!missing.isEmpty()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "REPORT_INCOMPLETE", "Complete these before submitting: " + String.join(", ", missing));
        r.setStatus(ActivityReport.Status.SUBMITTED);
        r.setSubmittedAt(Instant.now());
        audit.record("REPORT_SUBMITTED", "REPORT", r.getId(), "v" + r.getVersionNo());
        if (r.getActivity().getMinistry().getLeader() != null) {
            notifier.toUser(r.getActivity().getMinistry().getLeader().getId(), SecurityUtils.currentUserId().orElse(null), "REPORT_SUBMITTED", "Report awaiting your review",
                    "A report for " + r.getActivity().getTitle() + " was submitted.", "REPORT", r.getId());
        }
        return detail(r);
    }

    @Transactional
    public Detail review(UUID id, ReviewRequest req) {
        ActivityReport r = visible(id);
        User me = users.getReferenceById(SecurityUtils.currentUserId().orElseThrow());
        if (access.isAuthor(r)) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "SELF_REVIEW", "You cannot review your own report");
        String comments = blank(req.comments());
        ReportReview.Level level;
        ActivityReport.Status d = req.decision();
        if (r.getStatus() == ActivityReport.Status.SUBMITTED) {
            if (!access.isMinistryReviewer(r)) throw denied("Only the department leader reviews a newly submitted report");
            if (d != ActivityReport.Status.UNDER_REVIEW && d != ActivityReport.Status.RETURNED_FOR_REVISION) throw bad("The department review either forwards the report to the church or returns it");
            level = ReportReview.Level.MINISTRY;
        } else if (r.getStatus() == ActivityReport.Status.UNDER_REVIEW) {
            if (!access.isChurchReviewer()) throw denied("Only a church reviewer decides on a forwarded report");
            if (d != ActivityReport.Status.APPROVED && d != ActivityReport.Status.RETURNED_FOR_REVISION) throw bad("The church review either approves the report or returns it");
            level = ReportReview.Level.CHURCH;
        } else {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ILLEGAL_TRANSITION", "A report that is " + r.getStatus() + " cannot be reviewed");
        }
        if (d == ActivityReport.Status.RETURNED_FOR_REVISION && comments == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMENTS_REQUIRED", "Explain what must be revised");
        reviews.save(new ReportReview(r, me, level, d, comments));
        r.setStatus(d);
        audit.record("REPORT_" + d, "REPORT", r.getId(), level + (comments == null ? "" : ": " + comments));
        if (d == ActivityReport.Status.UNDER_REVIEW) {
            notifier.toPermission("REPORT_CHURCH_VIEW", me.getId(), "REPORT_FORWARDED", "Report awaiting church review", "The report for " + r.getActivity().getTitle() + " was forwarded.", "REPORT", r.getId());
        } else {
            notifier.toUser(r.getSubmittedBy().getId(), me.getId(), "REPORT_REVIEWED", d == ActivityReport.Status.APPROVED ? "Report approved" : "Report returned for revision",
                    r.getActivity().getTitle() + (comments == null ? "" : ": " + comments), "REPORT", r.getId());
        }
        return detail(r);
    }

    // ---- internals -----------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ActivityReport visible(UUID id) {
        ActivityReport r = reports.findById(id).orElseThrow(() -> new NotFoundException("Report not found"));
        if (!access.canView(r)) throw new NotFoundException("Report not found");
        return r;
    }

    private void requireEditable(ActivityReport r) {
        if (!access.isAuthor(r)) throw denied("Only the author can change this report");
        if (r.getStatus() != ActivityReport.Status.DRAFT && r.getStatus() != ActivityReport.Status.RETURNED_FOR_REVISION) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "REPORT_LOCKED", "A " + r.getStatus() + " report cannot be edited");
        }
    }

    private Detail detail(ActivityReport r) {
        boolean author = access.isAuthor(r);
        ActivityReport.Status s = r.getStatus();
        boolean editable = author && (s == ActivityReport.Status.DRAFT || s == ActivityReport.Status.RETURNED_FOR_REVISION);
        boolean newest = reports.findFirstByActivityIdOrderByVersionNoDesc(r.getActivity().getId()).map(l -> l.getId().equals(r.getId())).orElse(false);
        Activity a = r.getActivity();
        var can = new Capabilities(editable, editable,
                !author && s == ActivityReport.Status.SUBMITTED && access.isMinistryReviewer(r),
                !author && s == ActivityReport.Status.UNDER_REVIEW && access.isChurchReviewer(),
                s == ActivityReport.Status.APPROVED && newest && access.canAuthor(a));
        return new Detail(summary(r), r.getExecutedOn(), r.getLocation(), r.getAttendeeCount(), r.getAchievements(), r.getExpectedOutcomes(),
                r.getActualOutcomes(), r.getChallenges(), r.getLessonsLearned(), r.getRecommendations(), r.getActualExpenditure(), a.getEstimatedBudget(), can,
                reviews.findByReportIdOrderByReviewedAtDesc(r.getId()).stream().map(v -> new ReviewDto(v.getId(), v.getReviewLevel().name(), v.getDecision().name(),
                        v.getComments(), person(v.getReviewer()), v.getReviewedAt())).toList(),
                reports.findByActivityIdOrderByVersionNoDesc(a.getId()).stream().filter(access::canView).map(v -> new VersionRef(v.getId(), v.getVersionNo(), v.getStatus().name())).toList());
    }

    private static Summary summary(ActivityReport r) {
        Activity a = r.getActivity();
        return new Summary(r.getId(), a.getId(), a.getTitle(), a.getMinistry().getId(), a.getMinistry().getName(), r.getVersionNo(), r.getStatus().name(),
                person(r.getSubmittedBy()), r.getSubmittedAt(), r.getUpdatedAt());
    }

    private static PersonRef person(User u) { return new PersonRef(u.getId(), u.getFirstName() + " " + u.getLastName()); }
    private static ApiException denied(String m) { return new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", m); }
    private static ApiException bad(String m) { return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_DECISION", m); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static ActivityReport.Status parse(String s) {
        if (s == null || s.isBlank()) return null;
        try { return ActivityReport.Status.valueOf(s.trim().toUpperCase()); }
        catch (IllegalArgumentException e) { throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS", "Unknown report status"); }
    }
}
