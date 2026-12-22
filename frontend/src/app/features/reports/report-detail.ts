import { CurrencyPipe, DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { TextPromptData, TextPromptDialog, TextPromptResult } from '../activities/activity-dialogs';
import { REPORT_STATUS_CLASS, REPORT_STATUS_LABEL, ReportDetail, ReportForm, ReportsApi, ReviewDecision } from './reports.api';
import { ActivityDocumentsPanel } from '../documents/activity-documents';

@Component({
  selector: 'app-report-detail',
  imports: [DatePipe, CurrencyPipe, RouterLink, ReactiveFormsModule, ActivityDocumentsPanel],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-4xl space-y-5">
      <a routerLink="/reports" class="text-sm text-brand underline dark:text-white">&larr; All reports</a>
      @if (loading()) { <div class="skeleton h-40"></div><div class="skeleton h-64"></div> }
      @else if (error()) { <div class="card p-8 text-center" role="alert"><p class="text-danger">{{ error() }}</p><a routerLink="/reports" class="btn-ghost mt-4">Back to reports</a></div> }
      @else if (r(); as d) {
        <div class="card p-5">
          <div class="flex flex-wrap items-start justify-between gap-3">
            <div>
              <div class="flex flex-wrap items-center gap-3"><h2 class="text-2xl font-bold">Report: {{ d.summary.activityTitle }}</h2>
                <span class="badge" [class]="cls[d.summary.status]">{{ label[d.summary.status] }}</span><span class="badge bg-muted/20 text-muted">v{{ d.summary.versionNo }}</span></div>
              <p class="text-sm text-muted"><a [routerLink]="['/activities', d.summary.activityId]" class="underline">View activity</a> · {{ d.summary.ministryName }} · written by {{ d.summary.author.name }}</p>
            </div>
            <div class="flex flex-wrap gap-2" role="group" aria-label="Report actions">
              @if (d.can.submit) { <button type="button" class="btn-primary" (click)="submit()">Submit for review</button> }
              @if (d.can.reviewAsMinistry) {
                <button type="button" class="btn-primary" (click)="review('UNDER_REVIEW')">Forward to church</button>
                <button type="button" class="btn-ghost" (click)="review('RETURNED_FOR_REVISION')">Return for revision</button>
              }
              @if (d.can.reviewAsChurch) {
                <button type="button" class="btn-primary" (click)="review('APPROVED')">Approve</button>
                <button type="button" class="btn-ghost" (click)="review('RETURNED_FOR_REVISION')">Return for revision</button>
              }
              @if (d.can.newVersion) { <button type="button" class="btn-ghost" (click)="newVersion(d)">Write a correction (new version)</button> }
            </div>
          </div>
          @if (d.summary.status === 'RETURNED_FOR_REVISION' && d.reviews.length) {
            <p class="mt-4 rounded-lg bg-warning/10 p-3 text-sm text-warning" role="status"><strong>Returned:</strong> {{ d.reviews[0].comments }}</p>
          }
          @if (d.versions.length > 1) {
            <p class="mt-3 text-sm text-muted">Versions:
              @for (v of d.versions; track v.id) { <a [routerLink]="['/reports', v.id]" class="ml-2 underline" [class.font-bold]="v.id === d.summary.id">v{{ v.versionNo }}</a> }</p>
          }
        </div>

        @if (d.can.edit) {
          <form [formGroup]="form" (ngSubmit)="save()" class="card space-y-4 p-5" novalidate>
            <h3 class="font-semibold">Report content</h3>
            @if (formError()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ formError() }}</div> }
            <div class="grid gap-4 sm:grid-cols-3">
              <div class="field"><label for="r-date">Date executed</label><input id="r-date" type="date" formControlName="executedOn" class="input" [max]="today" /></div>
              <div class="field"><label for="r-att">Attendance</label><input id="r-att" type="number" min="0" formControlName="attendeeCount" class="input" [class.invalid]="form.controls.attendeeCount.invalid" />
                @if (form.controls.attendeeCount.invalid) { <p class="field-error">Enter 0 or more.</p> }</div>
              <div class="field"><label for="r-exp">Actual expenditure</label><input id="r-exp" type="number" min="0" step="0.01" formControlName="actualExpenditure" class="input" [class.invalid]="form.controls.actualExpenditure.invalid" />
                @if (form.controls.actualExpenditure.invalid) { <p class="field-error">Enter 0 or more.</p> }</div>
            </div>
            <div class="field"><label for="r-loc">Location</label><input id="r-loc" formControlName="location" class="input" /></div>
            @for (f of fields; track f.key) {
              <div class="field"><label [for]="'r-' + f.key">{{ f.label }}</label><textarea [id]="'r-' + f.key" rows="3" [formControlName]="f.key" class="input"></textarea></div>
            }
            <div class="flex justify-end gap-2"><button type="submit" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save draft' }}</button></div>
          </form>
        } @else {
          <div class="card p-5 text-sm">
            <dl class="grid gap-4 sm:grid-cols-4">
              <div><dt class="text-muted">Date executed</dt><dd class="font-medium">{{ d.executedOn ? (d.executedOn | date: 'mediumDate') : 'Not set' }}</dd></div>
              <div><dt class="text-muted">Attendance</dt><dd class="font-medium">{{ d.attendeeCount ?? 'Not set' }}</dd></div>
              <div><dt class="text-muted">Location</dt><dd class="font-medium">{{ d.location || 'Not set' }}</dd></div>
              <div><dt class="text-muted">Actual vs estimated spend</dt>
                <dd class="font-medium">{{ d.actualExpenditure !== undefined ? (d.actualExpenditure | currency: 'RWF' : 'symbol-narrow' : '1.0-2') : 'Not set' }} / {{ d.estimatedBudget | currency: 'RWF' : 'symbol-narrow' : '1.0-2' }}</dd></div>
            </dl>
            <div class="mt-4 grid gap-4 md:grid-cols-2">
              @for (f of fields; track f.key) { <div><h3 class="font-semibold">{{ f.label }}</h3><p class="mt-1 whitespace-pre-line text-muted">{{ text(d, f.key) || 'None.' }}</p></div> }
            </div>
          </div>
        }

        <div class="card"><h3 class="border-b border-line p-4 font-semibold">Review trail</h3>
          <ul class="divide-y divide-line text-sm">
            @for (v of d.reviews; track v.id) {
              <li class="p-3"><span class="badge" [class]="v.decision === 'RETURNED_FOR_REVISION' ? 'bg-danger/10 text-danger' : 'bg-success/15 text-success'">{{ v.level.toLowerCase() }}: {{ v.decision.replaceAll('_', ' ').toLowerCase() }}</span>
                <span class="ml-2">{{ v.reviewer.name }} · {{ v.at | date: 'medium' }}</span>@if (v.comments) { <p class="mt-1 text-muted">{{ v.comments }}</p> }</li>
            } @empty { <li class="p-4 text-muted">Not reviewed yet.</li> }
          </ul></div>
        <app-activity-documents [basePath]="'/api/v1/reports/' + d.summary.id + '/attachments'" heading="Photos and attachments" [withKind]="false" [canUpload]="d.can.edit" />
      }
    </section>`,
})
export class ReportDetailPage {
  /** Route param, bound via withComponentInputBinding. */
  readonly id = input.required<string>();

  private readonly api = inject(ReportsApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);
  protected readonly r = signal<ReportDetail | null>(null);
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly formError = signal<string | null>(null);
  protected readonly label = REPORT_STATUS_LABEL;
  protected readonly cls = REPORT_STATUS_CLASS;
  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly fields = [
    { key: 'achievements', label: 'Achievements' }, { key: 'expectedOutcomes', label: 'Expected outcomes' }, { key: 'actualOutcomes', label: 'Actual outcomes' },
    { key: 'challenges', label: 'Challenges' }, { key: 'lessonsLearned', label: 'Lessons learned' }, { key: 'recommendations', label: 'Recommendations' },
  ] as const;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    executedOn: [''], location: [''], attendeeCount: [null as number | null, [Validators.min(0)]], actualExpenditure: [null as number | null, [Validators.min(0)]],
    achievements: [''], expectedOutcomes: [''], actualOutcomes: [''], challenges: [''], lessonsLearned: [''], recommendations: [''],
  });

  constructor() { effect(() => this.load(this.id())); }

  private load(id: string): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.get(id).subscribe({ next: d => { this.show(d); this.loading.set(false); }, error: e => { this.error.set(errorMessage(e, 'Report not found.')); this.loading.set(false); } });
  }

  private show(d: ReportDetail): void {
    this.r.set(d);
    this.form.reset({
      executedOn: d.executedOn ?? '', location: d.location ?? '', attendeeCount: d.attendeeCount ?? null, actualExpenditure: d.actualExpenditure ?? null,
      achievements: d.achievements ?? '', expectedOutcomes: d.expectedOutcomes ?? '', actualOutcomes: d.actualOutcomes ?? '', challenges: d.challenges ?? '',
      lessonsLearned: d.lessonsLearned ?? '', recommendations: d.recommendations ?? '',
    });
  }

  protected text(d: ReportDetail, key: (typeof this.fields)[number]['key']): string | undefined { return d[key]; }

  private body(): ReportForm {
    const v = this.form.getRawValue();
    const t = (s: string) => s.trim() || null;
    return { executedOn: v.executedOn || null, location: t(v.location), attendeeCount: v.attendeeCount, actualExpenditure: v.actualExpenditure, achievements: t(v.achievements),
      expectedOutcomes: t(v.expectedOutcomes), actualOutcomes: t(v.actualOutcomes), challenges: t(v.challenges), lessonsLearned: t(v.lessonsLearned), recommendations: t(v.recommendations) };
  }

  protected save(): void {
    if (this.form.invalid || this.saving()) { this.form.markAllAsTouched(); return; }
    this.saving.set(true);
    this.formError.set(null);
    this.api.update(this.id(), this.body()).subscribe({
      next: d => { this.show(d); this.saving.set(false); this.toast.success('Draft saved.'); },
      error: e => { this.formError.set(errorMessage(e)); this.saving.set(false); },
    });
  }

  /** Saves the current text first so nothing typed is lost, then submits. */
  protected submit(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.formError.set(null);
    this.api.update(this.id(), this.body()).subscribe({
      next: () => this.run(this.api.submit(this.id()), 'Submitted for review.', true),
      error: e => this.formError.set(errorMessage(e)),
    });
  }

  private run(call: Observable<ReportDetail>, ok: string, form = false): void {
    call.subscribe({ next: d => { this.show(d); this.toast.success(ok); }, error: e => { const m = errorMessage(e); if (form) this.formError.set(m); else this.toast.error(m); } });
  }

  protected review(decision: ReviewDecision): void {
    const ret = decision === 'RETURNED_FOR_REVISION';
    const data: TextPromptData = { title: ret ? 'Return for revision' : decision === 'APPROVED' ? 'Approve report' : 'Forward to church review',
      label: ret ? 'What must be revised?' : 'Comments (optional)', required: ret, confirmLabel: ret ? 'Return' : decision === 'APPROVED' ? 'Approve' : 'Forward', danger: ret };
    this.dialog.open(TextPromptDialog, { data, width: '480px' }).afterClosed().subscribe((res: TextPromptResult | undefined) => {
      if (res) this.run(this.api.review(this.id(), decision, res.text || undefined), ret ? 'Returned to the author.' : decision === 'APPROVED' ? 'Report approved.' : 'Forwarded to church review.');
    });
  }

  protected newVersion(d: ReportDetail): void {
    this.api.create(d.summary.activityId).subscribe({ next: n => { this.toast.success('New version created.'); window.location.assign(`/reports/${n.summary.id}`); }, error: e => this.toast.error(errorMessage(e)) });
  }
}
