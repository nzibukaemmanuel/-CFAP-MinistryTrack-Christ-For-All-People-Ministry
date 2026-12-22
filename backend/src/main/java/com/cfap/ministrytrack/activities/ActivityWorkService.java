package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.activities.ActivityDtos.*;
import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.members.MinistryMemberRepository;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Day-to-day work on an activity: people assigned to it, its task list, and progress notes / change requests. */
@Service
public class ActivityWorkService {
    private final ActivityService activities;
    private final ActivityAccess access;
    private final ActivityAssignmentRepository assignments;
    private final ActivityTaskRepository tasks;
    private final MinistryMemberRepository members;
    private final com.cfap.ministrytrack.objectives.ObjectiveRepository objectives;
    private final UserRepository users;
    private final AuditService audit;

    public ActivityWorkService(ActivityService activities, ActivityAccess access, ActivityAssignmentRepository assignments,
                               ActivityTaskRepository tasks, MinistryMemberRepository members, UserRepository users, AuditService audit,
                               com.cfap.ministrytrack.objectives.ObjectiveRepository objectives) {
        this.objectives = objectives;
        this.activities = activities; this.access = access; this.assignments = assignments; this.tasks = tasks;
        this.members = members; this.users = users; this.audit = audit;
    }

    // ---- assignments ---------------------------------------------------------------------------------------------

    @Transactional
    public Detail assign(UUID activityId, AssignRequest r) {
        Activity a = openForWork(activityId);
        if (!access.isPlanner(a)) throw denied();
        User u = member(a, r.userId());
        var existing = assignments.findByActivityIdAndUserIdAndRole(a.getId(), u.getId(), r.role());
        if (existing.isPresent()) {
            if (existing.get().isActive()) throw new ApiException(HttpStatus.CONFLICT, "ALREADY_ASSIGNED", "This person already has that role on the activity");
            existing.get().reactivate(activities.currentUser());
        } else {
            assignments.save(new ActivityAssignment(a, u, r.role(), activities.currentUser()));
        }
        audit.record("ACTIVITY_ASSIGNED", "ACTIVITY", a.getId(), u.getId() + " as " + r.role());
        return activities.detail(a);
    }

    @Transactional
    public Detail unassign(UUID activityId, UUID assignmentId) {
        Activity a = openForWork(activityId);
        if (!access.isPlanner(a)) throw denied();
        ActivityAssignment x = assignments.findById(assignmentId).filter(s -> s.getActivity().getId().equals(a.getId()) && s.isActive())
                .orElseThrow(() -> new NotFoundException("Assignment not found"));
        x.remove(); // history is kept: the row stays with removed_at set
        audit.record("ACTIVITY_UNASSIGNED", "ACTIVITY", a.getId(), x.getUser().getId() + " as " + x.getRole());
        return activities.detail(a);
    }

    // ---- tasks ---------------------------------------------------------------------------------------------------

    @Transactional
    public Detail addTask(UUID activityId, TaskRequest r) {
        Activity a = openForWork(activityId);
        if (!access.canExecute(a)) throw denied();
        ActivityTask t = new ActivityTask(a, r.title().trim(), activities.currentUser());
        t.setDescription(ActivityService.blank(r.description()));
        t.setDueDate(r.dueDate());
        if (r.assigneeId() != null) t.setAssignee(member(a, r.assigneeId()));
        tasks.save(t);
        audit.record("ACTIVITY_TASK_ADDED", "ACTIVITY", a.getId(), t.getTitle());
        return activities.detail(a);
    }

    @Transactional
    public Detail updateTask(UUID activityId, UUID taskId, TaskUpdate r) {
        Activity a = openForWork(activityId);
        ActivityTask t = tasks.findById(taskId).filter(x -> x.getActivity().getId().equals(a.getId())).orElseThrow(() -> new NotFoundException("Task not found"));
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        boolean manager = access.canExecute(a);
        boolean assignee = t.getAssignee() != null && t.getAssignee().getId().equals(me);
        if (!manager && !assignee) throw denied();
        if (r.status() != null) t.setStatus(r.status());
        if (manager) { // assignees may only move their own task through its statuses
            if (r.title() != null && !r.title().isBlank()) t.setTitle(r.title().trim());
            if (r.description() != null) t.setDescription(ActivityService.blank(r.description()));
            if (r.dueDate() != null) t.setDueDate(r.dueDate());
            if (Boolean.TRUE.equals(r.clearAssignee())) t.setAssignee(null);
            else if (r.assigneeId() != null) t.setAssignee(member(a, r.assigneeId()));
        }
        audit.record("ACTIVITY_TASK_UPDATED", "ACTIVITY", a.getId(), t.getTitle() + " -> " + t.getStatus());
        return activities.detail(a);
    }

    // ---- progress and change requests ----------------------------------------------------------------------------

    @Transactional
    public Detail addProgress(UUID activityId, ProgressEntry r) {
        Activity a = activities.visible(activityId);
        if (!access.canExecute(a)) throw denied();
        Activity.Status s = a.getStatus();
        boolean running = s == Activity.Status.IN_PROGRESS || s == Activity.Status.DELAYED;
        boolean live = running || s == Activity.Status.APPROVED;
        if (!live) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ILLEGAL_STATE", "Progress can only be recorded on an approved or running activity");
        Integer pct = null;
        if (r.type() == ActivityProgress.Type.STATUS_CHANGE) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TYPE", "Status changes use the transition endpoint");
        if (r.type() == ActivityProgress.Type.PROGRESS_UPDATE) {
            if (!running) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ILLEGAL_STATE", "Start the activity before reporting progress");
            if (r.progressPercent() == null) throw new ApiException(HttpStatus.BAD_REQUEST, "PROGRESS_REQUIRED", "Provide a progress percentage");
            if (r.progressPercent() < a.getProgressPercent()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PROGRESS_REGRESSION", "Progress cannot go backwards");
            pct = r.progressPercent();
            a.setProgressPercent(pct);
        }
        activities.log(a, r.type(), s, s, pct, r.note().trim());
        audit.record("ACTIVITY_" + r.type(), "ACTIVITY", a.getId(), null);
        return activities.detail(a);
    }

    // ---- objectives -------------------------------------------------------------------------------------------

    /** Replaces the set of objectives this activity contributes to: church objectives or the ministry's own. */
    @Transactional
    public Detail setObjectives(UUID activityId, ObjectivesRequest r) {
        Activity a = openForWork(activityId);
        if (!access.isPlanner(a)) throw denied();
        java.util.Set<com.cfap.ministrytrack.objectives.Objective> next = new java.util.HashSet<>();
        for (UUID id : new java.util.LinkedHashSet<>(r.objectiveIds())) {
            var o = objectives.findById(id).orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNKNOWN_OBJECTIVE", "Objective not found"));
            boolean own = o.getScope() == com.cfap.ministrytrack.objectives.Objective.Scope.CHURCH || o.getMinistry().getId().equals(a.getMinistry().getId());
            if (!own) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "OBJECTIVE_MISMATCH", "Only church objectives or this department's own objectives can be linked");
            boolean already = a.getObjectives().contains(o);
            if (!already && o.getStatus() != com.cfap.ministrytrack.objectives.Objective.Status.ACTIVE) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "OBJECTIVE_NOT_ACTIVE", "Only active objectives can be linked");
            }
            next.add(o);
        }
        a.getObjectives().retainAll(next);
        a.getObjectives().addAll(next);
        audit.record("ACTIVITY_OBJECTIVES", "ACTIVITY", a.getId(), next.size() + " linked");
        return activities.detail(a);
    }

    // ---- internals -----------------------------------------------------------------------------------------------

    private Activity openForWork(UUID id) {
        Activity a = activities.visible(id);
        if (a.getStatus() == Activity.Status.COMPLETED || a.getStatus() == Activity.Status.CANCELLED) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVITY_CLOSED", "This activity is closed");
        }
        return a;
    }

    /** Assignees and task owners must currently belong to the activity's ministry. */
    private User member(Activity a, UUID userId) {
        User u = users.findById(userId).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_USER", "User not found"));
        boolean ok = members.existsByMinistryIdAndUserIdAndLeftOnIsNull(a.getMinistry().getId(), userId)
                || (a.getMinistry().getLeader() != null && a.getMinistry().getLeader().getId().equals(userId));
        if (!ok || !u.isEnabled()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_A_MEMBER", "Only active members of the department can be assigned");
        return u;
    }

    private static ApiException denied() { return new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You are not allowed to do this on this activity"); }
}
