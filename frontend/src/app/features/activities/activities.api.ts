import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';
import { PersonRef } from '../ministries/ministries.api';

export type ActivityStatus = 'DRAFT' | 'SUBMITTED' | 'APPROVED' | 'IN_PROGRESS' | 'COMPLETED' | 'DELAYED' | 'CANCELLED';
export type Priority = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export type PlanLevel = 'ANNUAL' | 'QUARTERLY' | 'MONTHLY';
export type AssignmentRole = 'COORDINATOR' | 'VOLUNTEER' | 'PARTICIPANT';
export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'DONE' | 'BLOCKED';
export type TransitionAction = 'SUBMIT' | 'START' | 'DELAY' | 'RESUME' | 'COMPLETE' | 'CANCEL';
export type DecisionKind = 'APPROVED' | 'REJECTED' | 'REVISION_REQUESTED';
export type ProgressType = 'PROGRESS_UPDATE' | 'CHALLENGE' | 'DELAY_EXPLANATION' | 'SCHEDULE_CHANGE_REQUEST' | 'BUDGET_CHANGE_REQUEST';

export interface ActivityCategory { id: string; name: string; active: boolean; }
export interface ActivitySummary {
  id: string; ministryId: string; ministryName: string; title: string; categoryName: string; status: ActivityStatus; priority: Priority;
  startAt: string; endAt: string; location: string | null; owner: PersonRef; progressPercent: number; requiresApproval: boolean;
}
export interface Capabilities {
  edit: boolean; submit: boolean; decide: boolean; start: boolean; delay: boolean; resume: boolean; complete: boolean;
  cancel: boolean; updateProgress: boolean; manageAssignments: boolean; manageTasks: boolean;
}
export interface Assignment { id: string; user: PersonRef; role: AssignmentRole; assignedAt: string; }
export interface Task { id: string; title: string; description: string | null; assignee: PersonRef | null; dueDate: string | null; status: TaskStatus; completedAt: string | null; }
export interface HistoryEntry { id: string; type: string; fromStatus: string | null; toStatus: string | null; progressPercent: number | null; note: string | null; by: PersonRef; at: string; }
export interface ApprovalEntry { id: string; decision: DecisionKind; comments: string | null; by: PersonRef; at: string; }
export interface Conflict { activityId: string; title: string; ministryName: string; startAt: string; endAt: string; kind: 'LOCATION' | 'OWNER'; }
export interface ActivityDetail {
  summary: ActivitySummary; categoryId: string; description: string | null; expectedOutcomes: string | null; targetAudience: string | null;
  planLevel: PlanLevel; expectedAttendance: number | null; estimatedBudget: number; requiredResources: string | null; statusReason: string | null;
  completionSummary: string | null; completedAt: string | null; cancellationReason: string | null; createdBy: PersonRef; createdAt: string;
  can: Capabilities; assignments: Assignment[]; tasks: Task[]; history: HistoryEntry[]; approvals: ApprovalEntry[]; conflicts: Conflict[];
  objectives: { id: string; title: string }[];
}
export interface CalendarEvent {
  id: string; title: string; ministryId: string; ministryName: string; startAt: string; endAt: string; location: string | null; status: ActivityStatus; priority: Priority;
}
export interface ActivityForm {
  ministryId: string; categoryId: string; title: string; description: string | null; expectedOutcomes: string | null; targetAudience: string | null;
  planLevel: PlanLevel; startAt: string; endAt: string; location: string | null; expectedAttendance: number | null; estimatedBudget: number;
  requiredResources: string | null; priority: Priority;
}
export interface ListFilter { q?: string; ministryId?: string; status?: string; mine?: boolean; page: number; size: number; }

const unwrap = <T>() => map((r: ApiResponse<T>) => r.data);

@Injectable({ providedIn: 'root' })
export class ActivitiesApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/activities';

  categories(): Observable<ActivityCategory[]> { return this.http.get<ApiResponse<ActivityCategory[]>>('/api/v1/activity-categories').pipe(unwrap()); }
  list(f: ListFilter): Observable<PageResponse<ActivitySummary>> {
    let params = new HttpParams().set('page', f.page).set('size', f.size);
    if (f.q) params = params.set('q', f.q);
    if (f.ministryId) params = params.set('ministryId', f.ministryId);
    if (f.status) params = params.set('status', f.status);
    if (f.mine) params = params.set('mine', true);
    return this.http.get<ApiResponse<PageResponse<ActivitySummary>>>(this.base, { params }).pipe(unwrap());
  }
  calendar(from: Date, to: Date, ministryId?: string): Observable<CalendarEvent[]> {
    let params = new HttpParams().set('from', from.toISOString()).set('to', to.toISOString());
    if (ministryId) params = params.set('ministryId', ministryId);
    return this.http.get<ApiResponse<CalendarEvent[]>>(`${this.base}/calendar`, { params }).pipe(unwrap());
  }
  get(id: string): Observable<ActivityDetail> { return this.http.get<ApiResponse<ActivityDetail>>(`${this.base}/${id}`).pipe(unwrap()); }
  create(body: ActivityForm): Observable<ActivityDetail> { return this.http.post<ApiResponse<ActivityDetail>>(this.base, body).pipe(unwrap()); }
  update(id: string, body: ActivityForm): Observable<ActivityDetail> { return this.http.put<ApiResponse<ActivityDetail>>(`${this.base}/${id}`, body).pipe(unwrap()); }
  transition(id: string, action: TransitionAction, reason?: string): Observable<ActivityDetail> {
    return this.http.post<ApiResponse<ActivityDetail>>(`${this.base}/${id}/transitions`, { action, reason: reason ?? null }).pipe(unwrap());
  }
  decide(id: string, decision: DecisionKind, comments?: string): Observable<ActivityDetail> {
    return this.http.post<ApiResponse<ActivityDetail>>(`${this.base}/${id}/decision`, { decision, comments: comments ?? null }).pipe(unwrap());
  }
  addProgress(id: string, type: ProgressType, note: string, progressPercent?: number): Observable<ActivityDetail> {
    return this.http.post<ApiResponse<ActivityDetail>>(`${this.base}/${id}/progress`, { type, note, progressPercent: progressPercent ?? null }).pipe(unwrap());
  }
  setObjectives(id: string, objectiveIds: string[]): Observable<ActivityDetail> {
    return this.http.put<ApiResponse<ActivityDetail>>(`${this.base}/${id}/objectives`, { objectiveIds }).pipe(unwrap());
  }
  assign(id: string, userId: string, role: AssignmentRole): Observable<ActivityDetail> {
    return this.http.post<ApiResponse<ActivityDetail>>(`${this.base}/${id}/assignments`, { userId, role }).pipe(unwrap());
  }
  unassign(id: string, assignmentId: string): Observable<ActivityDetail> {
    return this.http.delete<ApiResponse<ActivityDetail>>(`${this.base}/${id}/assignments/${assignmentId}`).pipe(unwrap());
  }
  addTask(id: string, body: { title: string; description: string | null; assigneeId: string | null; dueDate: string | null }): Observable<ActivityDetail> {
    return this.http.post<ApiResponse<ActivityDetail>>(`${this.base}/${id}/tasks`, body).pipe(unwrap());
  }
  updateTask(id: string, taskId: string, body: { status?: TaskStatus; assigneeId?: string; clearAssignee?: boolean }): Observable<ActivityDetail> {
    return this.http.patch<ApiResponse<ActivityDetail>>(`${this.base}/${id}/tasks/${taskId}`, body).pipe(unwrap());
  }
}

/** Display helpers shared by the list, detail and calendar. */
export const STATUS_LABEL: Record<ActivityStatus, string> = {
  DRAFT: 'Draft', SUBMITTED: 'Awaiting approval', APPROVED: 'Approved', IN_PROGRESS: 'In progress', COMPLETED: 'Completed', DELAYED: 'Delayed', CANCELLED: 'Cancelled',
};
export const STATUS_CLASS: Record<ActivityStatus, string> = {
  DRAFT: 'bg-muted/20 text-muted', SUBMITTED: 'bg-warning/15 text-warning', APPROVED: 'bg-brand/10 text-brand dark:text-white',
  IN_PROGRESS: 'bg-brand/15 text-brand dark:text-white', COMPLETED: 'bg-success/15 text-success', DELAYED: 'bg-danger/10 text-danger', CANCELLED: 'bg-muted/20 text-muted line-through',
};
