import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { ToastService } from '../../core/services/toast.service';
import { Pager, slicePage } from '../../shared/components/pager';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { errorMessage } from '../../shared/util/errors';
import { TextPromptData, TextPromptDialog, TextPromptResult } from '../activities/activity-dialogs';
import { AttendanceApi, AttendanceSession, AttendanceSummary } from './attendance.api';
import { NamedAttendanceDialog, SessionDialog } from './attendance-dialogs';

/** Attendance sessions for an activity. Rendered nothing for people without access to the figures. */
@Component({
  selector: 'app-activity-attendance',
  imports: [DatePipe, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (s(); as d) {
      <div class="card">
        <div class="flex items-center justify-between border-b border-line p-4">
          <h3 class="font-semibold">Attendance</h3>
          @if (d.canRecord) { <button type="button" class="btn-primary" (click)="record()">Record attendance</button> }
        </div>
        <dl class="grid gap-4 p-4 text-sm sm:grid-cols-4">
          <div><dt class="text-muted">Sessions</dt><dd class="text-xl font-bold">{{ d.sessionCount }}</dd></div>
          <div><dt class="text-muted">Total attendance</dt><dd class="text-xl font-bold">{{ d.totalAttendance }}</dd></div>
          <div><dt class="text-muted">Average per session</dt><dd class="text-xl font-bold">{{ d.averageAttendance }}</dd></div>
          <div><dt class="text-muted">First-timers</dt><dd class="text-xl font-bold">{{ d.firstTimers }}</dd></div>
        </dl>
        <div class="overflow-x-auto">
          <table class="w-full text-left text-sm">
            <caption class="sr-only">Attendance sessions</caption>
            <thead class="border-b border-line text-xs uppercase text-muted"><tr>
              <th scope="col" class="p-3">Date</th><th scope="col" class="p-3">Total</th><th scope="col" class="p-3">Visitors</th><th scope="col" class="p-3">First-timers</th>
              <th scope="col" class="p-3">Volunteers</th><th scope="col" class="p-3">Recorded by</th><th scope="col" class="p-3"><span class="sr-only">Actions</span></th></tr></thead>
            <tbody>
              @for (x of sessionRows(d.sessions); track x.id) {
                <tr class="border-b border-line last:border-0" [class.opacity-60]="x.voided">
                  <td class="p-3 whitespace-nowrap">{{ x.sessionDate | date: 'mediumDate' }}@if (x.title) { <span class="text-muted"> · {{ x.title }}</span> }
                    @if (x.voided) { <p class="text-xs text-danger">Voided: {{ x.voidReason }}</p> }</td>
                  <td class="p-3" [class.line-through]="x.voided">{{ x.total }}</td><td class="p-3">{{ x.visitors }}</td><td class="p-3">{{ x.firstTimers }}</td>
                  <td class="p-3">{{ x.volunteers }}</td><td class="p-3">{{ x.recordedBy.name }}</td>
                  <td class="p-3 text-right"><app-row-actions [items]="actions(x, d.canViewIndividual)" [label]="'Actions for the session on ' + (x.sessionDate | date: 'mediumDate')" /></td>
                </tr>
              } @empty { <tr><td colspan="7" class="p-4 text-muted">No attendance has been recorded yet.</td></tr> }
            </tbody>
          </table>
        </div>
        <div class="border-t border-line p-3"><app-pager [page]="sPage()" [total]="d.sessions.length" noun="session" (pageChange)="sPage.set($event)" /></div>
      </div>
    }`,
})
export class ActivityAttendancePanel {
  readonly activityId = input.required<string>();
  readonly ministryId = input.required<string>();
  private readonly api = inject(AttendanceApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);
  protected readonly s = signal<AttendanceSummary | null>(null);

  protected readonly sPage = signal(0);
  protected sessionRows(all: AttendanceSession[]): AttendanceSession[] { return slicePage(all, this.sPage()); }
  protected actions(x: AttendanceSession, canNames: boolean): RowAction[] {
    return [
      { label: 'View names', hidden: !canNames, run: () => this.names(x) },
      { label: 'Void session', danger: true, hidden: !x.canVoid, run: () => this.voidIt(x) },
    ];
  }

  constructor() { effect(() => this.load(this.activityId())); }

  private load(id: string): void { this.api.summary(id).subscribe({ next: d => this.s.set(d), error: () => this.s.set(null) }); }
  private reload(msg: string): void { this.toast.success(msg); this.load(this.activityId()); }

  protected record(): void {
    this.dialog.open(SessionDialog, { data: { activityId: this.activityId(), ministryId: this.ministryId() }, width: '560px' }).afterClosed()
      .subscribe((r: AttendanceSession | undefined) => r && this.reload('Attendance recorded.'));
  }
  protected names(x: AttendanceSession): void { this.dialog.open(NamedAttendanceDialog, { data: { sessionId: x.id }, width: '480px' }); }
  protected voidIt(x: AttendanceSession): void {
    const data: TextPromptData = { title: 'Void this session', label: 'Reason', required: true, confirmLabel: 'Void', danger: true, hint: 'The session is kept for the record but no longer counts.' };
    this.dialog.open(TextPromptDialog, { data, width: '480px' }).afterClosed().subscribe((r: TextPromptResult | undefined) => {
      if (r) this.api.voidSession(x.id, r.text).subscribe({ next: () => this.reload('Session voided.'), error: e => this.toast.error(errorMessage(e)) });
    });
  }
}
