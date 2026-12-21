import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { errorMessage } from '../../shared/util/errors';
import { Member, MinistriesApi } from '../ministries/ministries.api';
import { AttendanceApi, AttendanceSession, Engagement, NamedRecord, RecordForm } from './attendance.api';

/** Record one session: a head count, optionally the members present and the names of visitors. */
@Component({
  selector: 'app-session-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Record attendance</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content>
        @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="grid gap-4 sm:grid-cols-2">
          <div class="field"><label for="s-date">Date</label>
            <input id="s-date" type="date" [max]="today" formControlName="sessionDate" class="input" [class.invalid]="form.controls.sessionDate.invalid" /></div>
          <div class="field"><label for="s-title">Title (optional)</label><input id="s-title" formControlName="title" class="input" maxlength="200" /></div>
          <div class="field"><label for="s-total">Head count</label>
            <input id="s-total" type="number" min="0" formControlName="aggregateCount" class="input" /></div>
          <div class="field"><label for="s-vis">Visitors</label><input id="s-vis" type="number" min="0" formControlName="visitorCount" class="input" /></div>
          <div class="field"><label for="s-first">First-timers</label><input id="s-first" type="number" min="0" formControlName="firstTimerCount" class="input" /></div>
          <div class="field"><label for="s-vol">Volunteers</label><input id="s-vol" type="number" min="0" formControlName="volunteerCount" class="input" /></div>
        </div>
        <fieldset class="mt-4">
          <legend class="text-sm font-medium">Members present (optional)</legend>
          <p class="text-xs text-muted">Named attendance is only visible to people allowed to see individual data.</p>
          <div class="mt-2 grid max-h-40 gap-1 overflow-y-auto sm:grid-cols-2">
            @for (m of members(); track m.userId) {
              <label class="flex items-center gap-2 text-sm"><input type="checkbox" [checked]="present().has(m.userId)" (change)="toggle(m.userId)" /> {{ m.name }}</label>
            } @empty { <p class="text-sm text-muted">No active members.</p> }
          </div>
        </fieldset>
        <div class="field mt-4"><label for="s-names">Visitor names (optional, one per line)</label>
          <textarea id="s-names" rows="3" formControlName="visitorNames" class="input"></textarea></div>
        <div class="field mt-4"><label for="s-notes">Notes (optional)</label><textarea id="s-notes" rows="2" formControlName="notes" class="input" maxlength="1000"></textarea></div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">Save</button>
      </mat-dialog-actions>
    </form>`,
})
export class SessionDialog {
  protected readonly data = inject<{ activityId: string; ministryId: string }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<SessionDialog, AttendanceSession>);
  private readonly api = inject(AttendanceApi);
  protected readonly members = signal<Member[]>([]);
  protected readonly present = signal<Set<string>>(new Set());
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    sessionDate: [this.today, Validators.required], title: [''], aggregateCount: [null as number | null, [Validators.min(0)]],
    visitorCount: [0, [Validators.required, Validators.min(0)]], firstTimerCount: [0, [Validators.required, Validators.min(0)]],
    volunteerCount: [0, [Validators.required, Validators.min(0)]], visitorNames: [''], notes: [''],
  });

  constructor() {
    inject(MinistriesApi).members(this.data.ministryId, false).subscribe({ next: p => this.members.set(p.items), error: e => this.error.set(errorMessage(e)) });
  }

  protected toggle(id: string): void {
    this.present.update(s => { const n = new Set(s); if (n.has(id)) n.delete(id); else n.add(id); return n; });
  }

  protected save(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    const v = this.form.getRawValue();
    const records: RecordForm[] = [
      ...[...this.present()].map(userId => ({ userId, category: 'MEMBER' as const, firstTime: false, present: true })),
      ...v.visitorNames.split('\n').map(n => n.trim()).filter(Boolean).map(participantName => ({ participantName, category: 'VISITOR' as const, firstTime: false, present: true })),
    ];
    this.saving.set(true);
    this.api.record(this.data.activityId, {
      sessionDate: v.sessionDate, title: v.title.trim() || null, aggregateCount: v.aggregateCount, visitorCount: v.visitorCount, firstTimerCount: v.firstTimerCount,
      volunteerCount: v.volunteerCount, notes: v.notes.trim() || null, records,
    }).subscribe({ next: s => this.ref.close(s), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); } });
  }
}

/** Named attendance for one session. Only opened by people allowed to see individual data. */
@Component({
  selector: 'app-named-attendance-dialog',
  imports: [MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Who attended</h2>
    <mat-dialog-content>
      @if (error()) { <p role="alert" class="text-sm text-danger">{{ error() }}</p> }
      @else if (rows() === null) { <div class="skeleton h-24"></div> }
      @else {
        <ul class="divide-y divide-line text-sm">
          @for (r of rows(); track r.id) {
            <li class="flex items-center justify-between py-2"><span>{{ r.name }} <span class="text-muted">({{ r.category.toLowerCase() }}{{ r.firstTime ? ', first time' : '' }})</span></span>
              <span class="badge" [class]="r.present ? 'bg-success/15 text-success' : 'bg-muted/20 text-muted'">{{ r.present ? 'Present' : 'Absent' }}</span></li>
          } @empty { <li class="py-3 text-muted">No individual attendance was recorded for this session.</li> }
        </ul>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button type="button" class="btn-ghost" mat-dialog-close>Close</button></mat-dialog-actions>`,
})
export class NamedAttendanceDialog {
  private readonly data = inject<{ sessionId: string }>(MAT_DIALOG_DATA);
  protected readonly rows = signal<NamedRecord[] | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    inject(AttendanceApi).named(this.data.sessionId).subscribe({ next: r => this.rows.set(r), error: e => this.error.set(errorMessage(e)) });
  }
}

/** Rate a completed activity. Feedback is anonymous to leaders. */
@Component({
  selector: 'app-feedback-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Your feedback</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content>
        @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="field"><label for="f-rate">Rating</label>
          <select id="f-rate" formControlName="rating" class="input">
            @for (n of [5,4,3,2,1]; track n) { <option [value]="n">{{ n }} - {{ labels[n] }}</option> }</select></div>
        <div class="field mt-4"><label for="f-com">Comments (optional)</label><textarea id="f-com" rows="3" formControlName="comments" class="input" maxlength="2000"></textarea>
          <p class="text-xs text-muted">Leaders see your comment without your name.</p></div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">Send</button>
      </mat-dialog-actions>
    </form>`,
})
export class FeedbackDialog {
  protected readonly data = inject<{ activityId: string; current?: { rating: number; comments?: string } }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<FeedbackDialog, Engagement>);
  private readonly api = inject(AttendanceApi);
  protected readonly labels: Record<number, string> = { 1: 'Poor', 2: 'Fair', 3: 'Good', 4: 'Very good', 5: 'Excellent' };
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({ rating: [this.data.current?.rating ?? 5], comments: [this.data.current?.comments ?? ''] });

  protected save(): void {
    this.saving.set(true);
    const v = this.form.getRawValue();
    this.api.feedback(this.data.activityId, Number(v.rating), v.comments.trim() || null).subscribe({
      next: e => this.ref.close(e), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}
