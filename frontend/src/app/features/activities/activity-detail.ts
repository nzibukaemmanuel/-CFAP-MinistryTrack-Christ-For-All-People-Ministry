import { CurrencyPipe, DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { SignupsDialog } from '../portal/signups-dialog';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { ConfirmService } from '../../core/services/confirm.service';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { MinistriesApi, Ministry } from '../ministries/ministries.api';
import { ActivitiesApi, ActivityCategory, ActivityDetail, DecisionKind, STATUS_CLASS, STATUS_LABEL, Task, TaskStatus, TransitionAction } from './activities.api';
import { REPORT_STATUS_CLASS, REPORT_STATUS_LABEL, ReportsApi, VersionRef } from '../reports/reports.api';
import { ActivityDocumentsPanel } from '../documents/activity-documents';
import { ActivityFinancePanel } from '../finance/activity-finance';
import { ActivityAttendancePanel } from '../attendance/activity-attendance';
import { ActivityEngagementPanel } from '../attendance/activity-engagement';
import { ActivityFormDialog, AssignDialog, LinkObjectivesDialog, TaskDialog, TextPromptDialog, TextPromptData, TextPromptResult } from './activity-dialogs';

@Component({
  selector: 'app-activity-detail',
  imports: [DatePipe, CurrencyPipe, RouterLink, ActivityFinancePanel, ActivityAttendancePanel, ActivityEngagementPanel, ActivityDocumentsPanel],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-5xl space-y-5">
      <a routerLink="/activities" class="text-sm text-brand underline dark:text-white">&larr; All activities</a>

      @if (loading()) {
        <div class="skeleton h-40"></div><div class="skeleton h-64"></div>
      } @else if (error()) {
        <div class="card p-8 text-center" role="alert"><p class="text-danger">{{ error() }}</p><a routerLink="/activities" class="btn-ghost mt-4">Back to activities</a></div>
      } @else if (a(); as d) {
        <div class="card p-5">
          <div class="flex flex-wrap items-start justify-between gap-3">
            <div>
              <div class="flex flex-wrap items-center gap-3">
                <h2 class="text-2xl font-bold">{{ d.summary.title }}</h2>
                <span class="badge" [class]="cls[d.summary.status]">{{ label[d.summary.status] }}</span>
                @if (d.summary.priority === 'HIGH' || d.summary.priority === 'CRITICAL') { <span class="badge bg-danger/10 text-danger">{{ d.summary.priority }}</span> }
              </div>
              <p class="text-sm text-muted"><a [routerLink]="['/ministries', d.summary.ministryId]" class="underline">{{ d.summary.ministryName }}</a> · {{ d.summary.categoryName }}</p>
            </div>
            <div class="flex flex-wrap gap-2" role="group" aria-label="Activity actions">
              @if ((d.can.edit || d.can.decide || d.can.start) && ['APPROVED', 'IN_PROGRESS', 'DELAYED', 'COMPLETED'].includes(d.summary.status)) { <button type="button" class="btn-ghost" (click)="whoIsComing(d)">Who is coming</button> }
              @if (d.can.edit) { <button type="button" class="btn-ghost" (click)="edit(d)">Edit</button> }
              @if (d.can.submit) { <button type="button" class="btn-primary" (click)="submit(d)">Submit for approval</button> }
              @if (d.can.decide) {
                <button type="button" class="btn-primary" (click)="decide(d, 'APPROVED')">Approve</button>
                <button type="button" class="btn-ghost" (click)="decide(d, 'REVISION_REQUESTED')">Request changes</button>
                <button type="button" class="btn-ghost" (click)="decide(d, 'REJECTED')">Reject</button>
              }
              @if (d.can.start) { <button type="button" class="btn-primary" (click)="move(d, 'START')">Start</button> }
              @if (d.can.updateProgress) { <button type="button" class="btn-ghost" (click)="note(d)">Add update</button> }
              @if (d.can.complete) { <button type="button" class="btn-primary" (click)="complete(d)">Complete</button> }
              @if (d.can.delay) { <button type="button" class="btn-ghost" (click)="delay(d)">Mark delayed</button> }
              @if (d.can.resume) { <button type="button" class="btn-primary" (click)="move(d, 'RESUME')">Resume</button> }
              @if (d.can.cancel) { <button type="button" class="btn-ghost text-danger" (click)="cancel(d)">Cancel activity</button> }
            </div>
          </div>

          @if (d.statusReason) {
            <p class="mt-4 rounded-lg bg-warning/10 p-3 text-sm text-warning" role="status">
              <strong>{{ d.summary.status === 'DRAFT' ? 'Reviewer feedback:' : 'Reason:' }}</strong> {{ d.statusReason }}</p>
          }
          @if (d.cancellationReason) { <p class="mt-4 rounded-lg bg-muted/15 p-3 text-sm"><strong>Cancelled:</strong> {{ d.cancellationReason }}</p> }
          @if (d.conflicts.length) {
            <div class="mt-4 rounded-lg bg-warning/10 p-3 text-sm text-warning" role="alert">
              <p class="font-semibold">Schedule conflicts</p>
              <ul class="list-disc pl-5">
                @for (c of d.conflicts; track c.activityId) {
                  <li>{{ c.kind === 'LOCATION' ? 'Same location' : 'Same owner' }}: <a [routerLink]="['/activities', c.activityId]" class="underline">{{ c.title }}</a> ({{ c.ministryName }}, {{ c.startAt | date: 'short' }})</li>
                }
              </ul>
            </div>
          }

          <dl class="mt-4 grid gap-4 text-sm sm:grid-cols-2 lg:grid-cols-4">
            <div><dt class="text-muted">Starts</dt><dd class="font-medium">{{ d.summary.startAt | date: 'medium' }}</dd></div>
            <div><dt class="text-muted">Ends</dt><dd class="font-medium">{{ d.summary.endAt | date: 'medium' }}</dd></div>
            <div><dt class="text-muted">Location</dt><dd class="font-medium">{{ d.summary.location || 'Not set' }}</dd></div>
            <div><dt class="text-muted">Owner</dt><dd class="font-medium">{{ d.summary.owner.name }}</dd></div>
            <div><dt class="text-muted">Expected attendance</dt><dd class="font-medium">{{ d.expectedAttendance ?? 'Not set' }}</dd></div>
            <div><dt class="text-muted">Estimated budget</dt><dd class="font-medium">{{ d.estimatedBudget | currency: currency : 'symbol-narrow' : '1.0-2' }}</dd></div>
            <div><dt class="text-muted">Plan level</dt><dd class="font-medium">{{ d.planLevel }}</dd></div>
            <div><dt class="text-muted">Progress</dt><dd class="font-medium">{{ d.summary.progressPercent }}%</dd></div>
          </dl>
          <div class="mt-4 grid gap-4 text-sm md:grid-cols-2">
            <div><h3 class="font-semibold">Description</h3><p class="mt-1 whitespace-pre-line text-muted">{{ d.description || 'None.' }}</p></div>
            <div><h3 class="font-semibold">Expected outcomes</h3><p class="mt-1 whitespace-pre-line text-muted">{{ d.expectedOutcomes || 'None.' }}</p></div>
            <div><h3 class="font-semibold">Target audience</h3><p class="mt-1 text-muted">{{ d.targetAudience || 'None.' }}</p></div>
            <div><h3 class="font-semibold">Required resources</h3><p class="mt-1 whitespace-pre-line text-muted">{{ d.requiredResources || 'None.' }}</p></div>
          </div>
          @if (d.completionSummary) { <div class="mt-4 text-sm"><h3 class="font-semibold">Completion summary</h3><p class="mt-1 whitespace-pre-line text-muted">{{ d.completionSummary }}</p></div> }
        </div>

        <div class="grid gap-5 lg:grid-cols-2">
          <div class="card">
            <div class="flex items-center justify-between border-b border-line p-4"><h3 class="font-semibold">People</h3>
              @if (d.can.manageAssignments) { <button type="button" class="btn-ghost" (click)="assign(d)">Assign</button> }</div>
            <ul class="divide-y divide-line text-sm">
              @for (p of d.assignments; track p.id) {
                <li class="flex items-center justify-between p-3"><span>{{ p.user.name }} <span class="badge bg-brand/10 text-brand dark:text-white">{{ p.role.toLowerCase() }}</span></span>
                  @if (d.can.manageAssignments) { <button type="button" class="btn-ghost" (click)="unassign(d, p.id, p.user.name)" [attr.aria-label]="'Remove ' + p.user.name">Remove</button> }</li>
              } @empty { <li class="p-4 text-muted">Nobody assigned yet.</li> }
            </ul>
          </div>

          <div class="card">
            <div class="flex items-center justify-between border-b border-line p-4"><h3 class="font-semibold">Tasks</h3>
              @if (d.can.manageTasks) { <button type="button" class="btn-ghost" (click)="addTask(d)">Add task</button> }</div>
            <ul class="divide-y divide-line text-sm">
              @for (t of d.tasks; track t.id) {
                <li class="flex items-center justify-between gap-2 p-3">
                  <div><span [class.line-through]="t.status === 'DONE'">{{ t.title }}</span>
                    <div class="text-xs text-muted">{{ t.assignee?.name ?? 'Unassigned' }}@if (t.dueDate) { · due {{ t.dueDate | date: 'mediumDate' }} }</div></div>
                  @if (canMoveTask(d, t)) {
                    <select class="input !w-auto !py-1" [value]="t.status" (change)="setTask(d, t, $any($event.target).value)" [attr.aria-label]="'Status of ' + t.title">
                      <option value="TODO">To do</option><option value="IN_PROGRESS">In progress</option><option value="DONE">Done</option><option value="BLOCKED">Blocked</option></select>
                  } @else { <span class="badge bg-muted/20 text-muted">{{ t.status.replace('_', ' ').toLowerCase() }}</span> }
                </li>
              } @empty { <li class="p-4 text-muted">No tasks yet.</li> }
            </ul>
          </div>
        </div>

        <app-activity-documents [basePath]="'/api/v1/activities/' + d.summary.id + '/documents'" [canUpload]="d.can.edit || d.can.updateProgress" />
        @if (canSeeFinance) { <app-activity-finance [activityId]="d.summary.id" /> }
        @if (d.summary.status !== 'DRAFT' && d.summary.status !== 'SUBMITTED') { <app-activity-attendance [activityId]="d.summary.id" [ministryId]="d.summary.ministryId" /> <app-activity-engagement [activityId]="d.summary.id" /> }
        <div class="grid gap-5 lg:grid-cols-2">
          <div class="card">
            <div class="flex items-center justify-between border-b border-line p-4"><h3 class="font-semibold">Objectives</h3>
              @if (d.can.manageAssignments) { <button type="button" class="btn-ghost" (click)="linkObjectives(d)">Link objectives</button> }</div>
            <ul class="divide-y divide-line text-sm">
              @for (o of d.objectives; track o.id) { <li class="p-3"><a [routerLink]="['/objectives', o.id]" class="text-brand hover:underline dark:text-white">{{ o.title }}</a></li> }
              @empty { <li class="p-4 text-muted">Not linked to any objective.</li> }
            </ul>
          </div>
          <div class="card">
            <div class="flex items-center justify-between border-b border-line p-4"><h3 class="font-semibold">Reports</h3>
              @if (d.summary.status === 'COMPLETED' && canWriteReport && reportVersions().length === 0) { <button type="button" class="btn-primary" (click)="writeReport(d)">Write report</button> }</div>
            <ul class="divide-y divide-line text-sm">
              @for (v of reportVersions(); track v.id) { <li class="flex items-center justify-between p-3"><a [routerLink]="['/reports', v.id]" class="text-brand hover:underline dark:text-white">Version {{ v.versionNo }}</a><span class="badge" [class]="reportCls[v.status]">{{ reportLabel[v.status] }}</span></li> }
              @empty { <li class="p-4 text-muted">{{ d.summary.status === 'COMPLETED' ? 'No report has been written yet.' : 'A report can be written once the activity is completed.' }}</li> }
            </ul>
          </div>
        </div>

        @if (d.approvals.length) {
          <div class="card"><h3 class="border-b border-line p-4 font-semibold">Approval decisions</h3>
            <ul class="divide-y divide-line text-sm">
              @for (p of d.approvals; track p.id) {
                <li class="p-3"><span class="badge" [class]="p.decision === 'APPROVED' ? 'bg-success/15 text-success' : 'bg-warning/15 text-warning'">{{ p.decision.replace('_', ' ').toLowerCase() }}</span>
                  <span class="ml-2">{{ p.by.name }} · {{ p.at | date: 'medium' }}</span>@if (p.comments) { <p class="mt-1 text-muted">{{ p.comments }}</p> }</li>
              }
            </ul></div>
        }

        <div class="card"><h3 class="border-b border-line p-4 font-semibold">History</h3>
          <ol class="divide-y divide-line text-sm">
            @for (h of d.history; track h.id) {
              <li class="p-3">
                <span class="font-medium">{{ describe(h.type, h.fromStatus, h.toStatus, h.progressPercent) }}</span>
                <span class="text-muted"> · {{ h.by.name }} · {{ h.at | date: 'medium' }}</span>
                @if (h.note) { <p class="mt-1 whitespace-pre-line text-muted">{{ h.note }}</p> }
              </li>
            }
          </ol></div>
      }
    </section>`,
})
export class ActivityDetailPage {
  /** Route param, bound via withComponentInputBinding. */
  readonly id = input.required<string>();

  private readonly api = inject(ActivitiesApi);
  private readonly dialog = inject(MatDialog);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);
  protected whoIsComing(d: { summary: { id: string; title: string } }): void {
    this.dialog.open(SignupsDialog, { data: { title: d.summary.title, activityId: d.summary.id }, width: '640px', maxHeight: '90vh', autoFocus: 'dialog' });
  }
  protected readonly a = signal<ActivityDetail | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly label = STATUS_LABEL;
  protected readonly cls = STATUS_CLASS;
  protected readonly currency = 'RWF';
  protected readonly reportVersions = signal<VersionRef[]>([]);
  protected readonly reportLabel = REPORT_STATUS_LABEL;
  protected readonly reportCls = REPORT_STATUS_CLASS;
  protected readonly canWriteReport = inject(AuthService).hasPermission('REPORT_SUBMIT');
  protected readonly canSeeFinance = ['FINANCE_VIEW', 'BUDGET_REQUEST', 'EXPENDITURE_RECORD'].some(p => inject(AuthService).hasPermission(p));
  private readonly reports = inject(ReportsApi);
  private categories: ActivityCategory[] = [];
  private ministries: Ministry[] = [];

  constructor() {
    this.api.categories().subscribe({ next: c => (this.categories = c), error: () => (this.categories = []) });
    inject(MinistriesApi).list({ status: 'ACTIVE', page: 0, size: 100 }).subscribe({ next: p => (this.ministries = p.items), error: () => (this.ministries = []) });
    effect(() => { const id = this.id(); this.load(id); });
  }

  private load(id: string): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.get(id).subscribe({
      next: d => { this.a.set(d); this.loading.set(false); this.loadReports(id); },
      error: e => { this.error.set(errorMessage(e, 'Activity not found.')); this.loading.set(false); },
    });
  }

  private loadReports(id: string): void {
    this.reports.forActivity(id).subscribe({ next: v => this.reportVersions.set(v), error: () => this.reportVersions.set([]) });
  }

  protected linkObjectives(d: ActivityDetail): void {
    this.dialog.open(LinkObjectivesDialog, { data: { activityId: d.summary.id, ministryId: d.summary.ministryId, current: d.objectives.map(o => o.id) }, width: '520px' })
      .afterClosed().subscribe((u: ActivityDetail | undefined) => { if (u) { this.a.set(u); this.toast.success('Objectives updated.'); } });
  }

  protected writeReport(d: ActivityDetail): void {
    this.reports.create(d.summary.id).subscribe({ next: r => { this.toast.success('Report draft created.'); void this.router.navigate(['/reports', r.summary.id]); }, error: e => this.toast.error(errorMessage(e)) });
  }

  /** Run a server call that returns the updated activity, with a toast on success or failure. */
  private run(call: Observable<ActivityDetail>, ok: string): void {
    call.subscribe({ next: d => { this.a.set(d); this.toast.success(ok); }, error: e => this.toast.error(errorMessage(e)) });
  }

  private prompt(data: TextPromptData, then: (r: TextPromptResult) => void): void {
    this.dialog.open(TextPromptDialog, { data, width: '480px' }).afterClosed().subscribe((r: TextPromptResult | undefined) => r && then(r));
  }

  protected describe(type: string, from: string | null, to: string | null, pct: number | null): string {
    const pretty = (s: string | null) => (s ? STATUS_LABEL[s as keyof typeof STATUS_LABEL] ?? s : '');
    switch (type) {
      case 'STATUS_CHANGE': return from ? `${pretty(from)} → ${pretty(to)}` : `Created as ${pretty(to)}`;
      case 'PROGRESS_UPDATE': return `Progress updated to ${pct}%`;
      case 'CHALLENGE': return 'Challenge reported';
      case 'DELAY_EXPLANATION': return 'Delay explained';
      case 'SCHEDULE_CHANGE_REQUEST': return 'Schedule change requested';
      case 'BUDGET_CHANGE_REQUEST': return 'Budget change requested';
      default: return type;
    }
  }

  protected edit(d: ActivityDetail): void {
    const mine = this.ministries.filter(m => m.canManageMembers || m.id === d.summary.ministryId);
    this.dialog.open(ActivityFormDialog, { data: { ministries: mine, categories: this.categories, activity: d }, width: '720px', autoFocus: 'first-tabbable' })
      .afterClosed().subscribe((u: ActivityDetail | undefined) => { if (u) { this.a.set(u); this.toast.success('Draft updated.'); } });
  }

  protected submit(d: ActivityDetail): void {
    this.confirm.ask({ title: 'Submit for approval?', message: 'The plan can no longer be edited unless a reviewer sends it back.', confirmLabel: 'Submit' })
      .subscribe(ok => ok && this.run(this.api.transition(d.summary.id, 'SUBMIT'), 'Submitted for approval.'));
  }

  protected move(d: ActivityDetail, action: TransitionAction): void {
    this.run(this.api.transition(d.summary.id, action), action === 'START' ? 'Activity started.' : 'Activity resumed.');
  }

  protected delay(d: ActivityDetail): void {
    this.prompt({ title: 'Mark as delayed', label: 'Why is it delayed?', required: true, confirmLabel: 'Mark delayed' },
      r => this.run(this.api.transition(d.summary.id, 'DELAY', r.text), 'Marked as delayed.'));
  }

  protected complete(d: ActivityDetail): void {
    this.prompt({ title: 'Complete activity', label: 'Completion summary', hint: 'What happened and what was achieved?', required: true, confirmLabel: 'Complete' },
      r => this.run(this.api.transition(d.summary.id, 'COMPLETE', r.text), 'Activity completed.'));
  }

  protected cancel(d: ActivityDetail): void {
    this.prompt({ title: 'Cancel activity', label: 'Reason for cancelling', hint: 'The activity and its history are kept.', required: true, confirmLabel: 'Cancel activity', danger: true },
      r => this.run(this.api.transition(d.summary.id, 'CANCEL', r.text), 'Activity cancelled.'));
  }

  protected decide(d: ActivityDetail, decision: DecisionKind): void {
    const approve = decision === 'APPROVED';
    this.prompt({ title: approve ? 'Approve activity' : decision === 'REJECTED' ? 'Reject activity' : 'Request changes',
      label: approve ? 'Comments (optional)' : 'Feedback for the planner', required: !approve, confirmLabel: approve ? 'Approve' : 'Send', danger: decision === 'REJECTED',
      hint: approve ? undefined : 'The activity returns to draft with your feedback.' },
      r => this.run(this.api.decide(d.summary.id, decision, r.text || undefined), approve ? 'Activity approved.' : 'Feedback sent.'));
  }

  protected note(d: ActivityDetail): void {
    const running = d.summary.status === 'IN_PROGRESS' || d.summary.status === 'DELAYED';
    const options = [
      ...(running ? [{ value: 'PROGRESS_UPDATE', label: 'Progress update' }] : []),
      { value: 'CHALLENGE', label: 'Challenge' }, { value: 'DELAY_EXPLANATION', label: 'Delay explanation' },
      { value: 'SCHEDULE_CHANGE_REQUEST', label: 'Schedule change request' }, { value: 'BUDGET_CHANGE_REQUEST', label: 'Budget change request' },
    ];
    this.dialog.open(TextPromptDialog, { width: '480px', data: { title: 'Add an update', label: 'Note', required: true, confirmLabel: 'Save', options, optionLabel: 'Type',
      percent: running ? { min: d.summary.progressPercent } : undefined } satisfies TextPromptData })
      .afterClosed().subscribe((r: TextPromptResult | undefined) => {
        if (!r) return;
        const type = r.option as 'PROGRESS_UPDATE';
        this.run(this.api.addProgress(d.summary.id, type, r.text, type === 'PROGRESS_UPDATE' ? r.percent : undefined), 'Update recorded.');
      });
  }

  protected assign(d: ActivityDetail): void {
    this.dialog.open(AssignDialog, { data: { activityId: d.summary.id, ministryId: d.summary.ministryId }, width: '440px' }).afterClosed()
      .subscribe((u: ActivityDetail | undefined) => { if (u) { this.a.set(u); this.toast.success('Person assigned.'); } });
  }

  protected unassign(d: ActivityDetail, assignmentId: string, name: string): void {
    this.confirm.ask({ title: 'Remove assignment?', message: `${name} will no longer be assigned to this activity.`, confirmLabel: 'Remove', danger: true })
      .subscribe(ok => ok && this.run(this.api.unassign(d.summary.id, assignmentId), 'Assignment removed.'));
  }

  protected addTask(d: ActivityDetail): void {
    this.dialog.open(TaskDialog, { data: { activityId: d.summary.id, ministryId: d.summary.ministryId }, width: '520px' }).afterClosed()
      .subscribe((u: ActivityDetail | undefined) => { if (u) { this.a.set(u); this.toast.success('Task added.'); } });
  }

  /** Managers can move any task; assignees only their own (the server enforces this). */
  protected canMoveTask(d: ActivityDetail, t: Task): boolean {
    return d.can.manageTasks || (t.assignee !== null && t.assignee.id === this.myId() && !['COMPLETED', 'CANCELLED'].includes(d.summary.status));
  }

  private myId(): string | null { return this.auth.user()?.id ?? null; }
  private readonly auth = inject(AuthService);

  protected setTask(d: ActivityDetail, t: Task, status: TaskStatus): void {
    this.run(this.api.updateTask(d.summary.id, t.id, { status }), 'Task updated.');
  }
}
