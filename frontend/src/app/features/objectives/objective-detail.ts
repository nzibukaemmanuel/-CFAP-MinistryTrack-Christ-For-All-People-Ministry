import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { ConfirmService } from '../../core/services/confirm.service';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { MinistriesApi, Ministry } from '../ministries/ministries.api';
import { Indicator, Measurement, OBJECTIVE_STATUS_CLASS, ObjectiveDetail, ObjectiveStatus, ObjectivesApi, ObjectiveSummary, RATING_LABEL } from './objectives.api';
import { IndicatorDialog, MeasurementDialog, ObjectiveFormDialog } from './objective-dialogs';

@Component({
  selector: 'app-objective-detail',
  imports: [DatePipe, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-5xl space-y-5">
      <a routerLink="/objectives" class="text-sm text-brand underline dark:text-white">&larr; All objectives</a>
      @if (loading()) { <div class="skeleton h-40"></div><div class="skeleton h-64"></div> }
      @else if (error()) { <div class="card p-8 text-center" role="alert"><p class="text-danger">{{ error() }}</p><a routerLink="/objectives" class="btn-ghost mt-4">Back to objectives</a></div> }
      @else if (o(); as d) {
        <div class="card p-5">
          <div class="flex flex-wrap items-start justify-between gap-3">
            <div>
              <div class="flex flex-wrap items-center gap-3"><h2 class="text-2xl font-bold">{{ d.summary.title }}</h2>
                <span class="badge" [class]="cls[d.summary.status]">{{ d.summary.status.toLowerCase() }}</span></div>
              <p class="text-sm text-muted">
                {{ d.summary.scope === 'CHURCH' ? 'Church-wide objective' : d.summary.ministryName }}
                @if (d.summary.parent) { · supports <a [routerLink]="['/objectives', d.summary.parent.id]" class="underline">{{ d.summary.parent.title }}</a> }
              </p>
            </div>
            @if (d.summary.canManage) {
              <div class="flex flex-wrap gap-2" role="group" aria-label="Objective actions">
                <button type="button" class="btn-ghost" (click)="edit(d)">Edit</button>
                @if (d.summary.status === 'DRAFT') { <button type="button" class="btn-primary" (click)="setStatus(d, 'ACTIVE')">Activate</button> }
                @if (d.summary.status === 'ACTIVE') { <button type="button" class="btn-primary" (click)="setStatus(d, 'ACHIEVED')">Mark achieved</button> }
                @if (d.summary.status === 'ACHIEVED') { <button type="button" class="btn-ghost" (click)="setStatus(d, 'ACTIVE')">Reopen</button> }
                <button type="button" class="btn-ghost text-danger" (click)="close(d)">Close</button>
              </div>
            }
          </div>
          <dl class="mt-4 grid gap-4 text-sm sm:grid-cols-3">
            <div><dt class="text-muted">Period</dt><dd class="font-medium">{{ d.summary.startDate | date: 'mediumDate' }} – {{ d.summary.endDate | date: 'mediumDate' }}</dd></div>
            <div><dt class="text-muted">Overall progress</dt><dd class="font-medium">{{ d.summary.progressPercent !== undefined ? d.summary.progressPercent + '%' : 'Not measured yet' }}</dd></div>
            <div><dt class="text-muted">Active indicators</dt><dd class="font-medium">{{ d.summary.indicatorCount }}</dd></div>
          </dl>
          <div class="mt-4 grid gap-4 text-sm md:grid-cols-2">
            <div><h3 class="font-semibold">Description</h3><p class="mt-1 whitespace-pre-line text-muted">{{ d.description || 'None.' }}</p></div>
            <div><h3 class="font-semibold">Expected outcomes</h3><p class="mt-1 whitespace-pre-line text-muted">{{ d.expectedOutcomes || 'None.' }}</p></div>
          </div>
          @if (d.children.length) {
            <div class="mt-4 text-sm"><h3 class="font-semibold">Supported by</h3>
              <ul class="mt-1 list-disc pl-5">@for (c of d.children; track c.id) { <li><a [routerLink]="['/objectives', c.id]" class="underline">{{ c.title }}</a></li> }</ul></div>
          }
        </div>

        <div class="flex items-center justify-between"><h3 class="text-lg font-semibold">Performance indicators</h3>
          @if (d.summary.canManage) { <button type="button" class="btn-primary" (click)="addIndicator(d)">Add indicator</button> }</div>

        @for (i of d.indicators; track i.id) {
          <div class="card p-4" [class.opacity-70]="!i.active">
            <div class="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h4 class="font-semibold">{{ i.name }} @if (!i.active) { <span class="badge bg-muted/20 text-muted">inactive</span> }</h4>
                <p class="text-xs text-muted">{{ typeLabel(i) }}@if (i.type !== 'QUALITATIVE') { · baseline {{ i.baseline }} → target {{ i.target }}{{ i.unit ? ' ' + i.unit : '' }} }@if (i.lowerIsBetter) { · lower is better }</p>
              </div>
              @if (d.summary.canManage) {
                <div class="flex gap-2">
                  @if (i.active) { <button type="button" class="btn-primary" (click)="measure(d, i)">Record</button> }
                  <button type="button" class="btn-ghost" (click)="editIndicator(d, i)">Edit</button>
                </div>
              }
            </div>
            <div class="mt-3 flex items-center gap-3">
              @if (i.progressPercent !== undefined) {
                <div class="h-2 flex-1 overflow-hidden rounded bg-line" role="progressbar" [attr.aria-valuenow]="i.progressPercent" aria-valuemin="0" aria-valuemax="100" [attr.aria-label]="'Progress of ' + i.name"><div class="h-full bg-brand" [style.width.%]="i.progressPercent"></div></div>
                <span class="w-14 text-right text-sm font-medium">{{ i.progressPercent }}%</span>
              } @else { <span class="text-sm text-muted">No measurements yet.</span> }
            </div>
            @if (i.measurements.length) {
              <details class="mt-3 text-sm"><summary class="cursor-pointer text-brand dark:text-white">Measurement history ({{ i.measurements.length }})</summary>
                <ul class="mt-2 divide-y divide-line">
                  @for (m of i.measurements; track m.id) {
                    <li class="flex flex-wrap items-center justify-between gap-2 py-2" [class.text-muted]="m.superseded">
                      <span [class.line-through]="m.superseded"><strong>{{ reading(m) }}</strong> on {{ m.measuredOn | date: 'mediumDate' }} by {{ m.by.name }}@if (m.notes) { · {{ m.notes }} }
                        @if (m.supersedesId) { <span class="badge bg-warning/15 text-warning">correction</span> }</span>
                      @if (m.superseded) { <span class="text-xs">replaced</span> }
                      @else if (d.summary.canManage && i.active) { <button type="button" class="btn-ghost" (click)="correct(d, i, m)" [attr.aria-label]="'Correct reading from ' + m.measuredOn">Correct</button> }
                    </li>
                  }
                </ul></details>
            }
          </div>
        } @empty { <div class="card p-8 text-center text-muted">No indicators defined yet.</div> }
      }
    </section>`,
})
export class ObjectiveDetailPage {
  /** Route param, bound via withComponentInputBinding. */
  readonly id = input.required<string>();

  private readonly api = inject(ObjectivesApi);
  private readonly dialog = inject(MatDialog);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  protected readonly o = signal<ObjectiveDetail | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly cls = OBJECTIVE_STATUS_CLASS;
  private ministries: Ministry[] = [];
  private church: ObjectiveSummary[] = [];

  constructor() {
    inject(MinistriesApi).list({ status: 'ACTIVE', page: 0, size: 100 }).subscribe({ next: p => (this.ministries = p.items), error: () => (this.ministries = []) });
    this.api.list({ scope: 'CHURCH', page: 0, size: 100 }).subscribe({ next: p => (this.church = p.items), error: () => (this.church = []) });
    effect(() => this.load(this.id()));
  }

  private load(id: string): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.get(id).subscribe({ next: d => { this.o.set(d); this.loading.set(false); }, error: e => { this.error.set(errorMessage(e, 'Objective not found.')); this.loading.set(false); } });
  }

  private run(call: Observable<ObjectiveDetail>, ok: string): void {
    call.subscribe({ next: d => { this.o.set(d); this.toast.success(ok); }, error: e => this.toast.error(errorMessage(e)) });
  }

  protected typeLabel(i: Indicator): string {
    return { COUNT: 'Count', PERCENTAGE: 'Percentage', AMOUNT: 'Amount', MILESTONE: 'Milestones', QUALITATIVE: 'Qualitative rating' }[i.type];
  }

  protected reading(m: Measurement): string { return m.rating ? RATING_LABEL[m.rating] : String(m.value); }

  protected edit(d: ObjectiveDetail): void {
    const data = { ministries: this.ministries, churchObjectives: this.church.filter(c => c.id !== d.summary.id), canChurch: d.summary.scope === 'CHURCH', canMinistry: d.summary.scope === 'MINISTRY', objective: d };
    this.dialog.open(ObjectiveFormDialog, { data, width: '640px', autoFocus: 'first-tabbable' }).afterClosed()
      .subscribe((u: ObjectiveDetail | undefined) => { if (u) { this.o.set(u); this.toast.success('Objective updated.'); } });
  }

  protected setStatus(d: ObjectiveDetail, s: ObjectiveStatus): void { this.run(this.api.setStatus(d.summary.id, s), 'Status updated.'); }

  protected close(d: ObjectiveDetail): void {
    this.confirm.ask({ title: 'Close objective?', message: 'A closed objective and its indicators can no longer be changed. Its history is kept.', confirmLabel: 'Close', danger: true })
      .subscribe(ok => ok && this.run(this.api.setStatus(d.summary.id, 'CLOSED'), 'Objective closed.'));
  }

  private open(component: typeof IndicatorDialog | typeof MeasurementDialog, data: object, ok: string): void {
    this.dialog.open(component as never, { data, width: '520px', autoFocus: 'first-tabbable' }).afterClosed()
      .subscribe((u: ObjectiveDetail | undefined) => { if (u) { this.o.set(u); this.toast.success(ok); } });
  }

  protected addIndicator(d: ObjectiveDetail): void { this.open(IndicatorDialog, { objectiveId: d.summary.id }, 'Indicator added.'); }
  protected editIndicator(d: ObjectiveDetail, i: Indicator): void { this.open(IndicatorDialog, { objectiveId: d.summary.id, indicator: i }, 'Indicator updated.'); }
  protected measure(d: ObjectiveDetail, i: Indicator): void { this.open(MeasurementDialog, { objectiveId: d.summary.id, indicator: i }, 'Measurement recorded.'); }
  protected correct(d: ObjectiveDetail, i: Indicator, m: Measurement): void { this.open(MeasurementDialog, { objectiveId: d.summary.id, indicator: i, correcting: m }, 'Correction recorded.'); }
}
