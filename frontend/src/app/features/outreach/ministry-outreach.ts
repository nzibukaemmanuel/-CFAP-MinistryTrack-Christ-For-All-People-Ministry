import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { TextPromptData, TextPromptDialog, TextPromptResult } from '../activities/activity-dialogs';
import { OutreachDialog } from './outreach-dialog';
import { Indicator, OutreachApi, OutreachRecord, Summary, TYPE_LABEL } from './outreach.api';

/** Aggregate outreach and spiritual-development indicators for a ministry. Hidden when the server refuses access. */
@Component({
  selector: 'app-ministry-outreach',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (ok()) {
      <div class="card">
        <div class="flex items-center justify-between border-b border-line p-4">
          <h3 class="font-semibold">Outreach and spiritual development</h3>
          @if (canSubmit()) { <button type="button" class="btn-primary" (click)="add()">Record impact</button> }
        </div>
        <ul class="grid gap-3 p-4 text-sm sm:grid-cols-2 lg:grid-cols-3">
          @for (t of summary()?.totals ?? []; track t.indicator) {
            <li class="rounded-lg border border-line p-3"><p class="text-muted">{{ t.label }}</p><p class="text-xl font-bold">{{ t.quantity }}</p><p class="text-xs text-muted">{{ t.records }} record{{ t.records === 1 ? '' : 's' }}</p></li>
          } @empty { <li class="text-muted">No figures recorded yet.</li> }
        </ul>
        <ul class="divide-y divide-line border-t border-line text-sm">
          @for (r of records(); track r.id) {
            <li class="space-y-1 p-3" [class.opacity-60]="r.voided">
              <div class="flex flex-wrap items-center justify-between gap-2">
                <span><strong>{{ r.indicatorLabel }}</strong>@if (r.quantity !== undefined && r.quantity !== null) { : {{ r.quantity }} }
                  <span class="text-muted"> · {{ typeLabel[r.type] }} · {{ r.periodStart | date: 'mediumDate' }} – {{ r.periodEnd | date: 'mediumDate' }}</span></span>
                @if (r.canVoid) { <button type="button" class="btn-ghost" (click)="voidIt(r)">Void</button> }
              </div>
              @if (r.narrative) { <p class="text-muted">{{ r.narrative }}</p> }
              @if (r.narrativeHidden) { <p class="text-xs text-muted">A confidential narrative is attached.</p> }
              @if (r.voided) { <p class="text-xs text-danger">Voided: {{ r.voidReason }}</p> }
            </li>
          }
        </ul>
      </div>
    }`,
})
export class MinistryOutreach {
  readonly ministryId = input.required<string>();
  readonly canSubmit = input(false);
  private readonly api = inject(OutreachApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);
  protected readonly typeLabel = TYPE_LABEL;
  protected readonly ok = signal(false);
  protected readonly summary = signal<Summary | null>(null);
  protected readonly records = signal<OutreachRecord[]>([]);
  private indicators: Indicator[] = [];

  constructor() { effect(() => this.load(this.ministryId())); }

  private load(id: string): void {
    this.api.ministrySummary(id).subscribe({ next: s => { this.summary.set(s); this.ok.set(true); }, error: () => this.ok.set(false) });
    this.api.list(id, 0, 20).subscribe({ next: p => this.records.set(p.items), error: () => this.records.set([]) });
  }
  private reload(msg: string): void { this.toast.success(msg); this.load(this.ministryId()); }

  protected add(): void {
    const open = () => this.dialog.open(OutreachDialog, { data: { ministryId: this.ministryId(), indicators: this.indicators }, width: '560px' }).afterClosed()
      .subscribe((r: OutreachRecord | undefined) => r && this.reload('Recorded.'));
    if (this.indicators.length) open();
    else this.api.indicators().subscribe({ next: i => { this.indicators = i; open(); }, error: e => this.toast.error(errorMessage(e)) });
  }
  protected voidIt(r: OutreachRecord): void {
    const data: TextPromptData = { title: 'Void this record', label: 'Reason', required: true, confirmLabel: 'Void', danger: true, hint: 'It is kept for the record but no longer counts toward totals.' };
    this.dialog.open(TextPromptDialog, { data, width: '480px' }).afterClosed().subscribe((x: TextPromptResult | undefined) => {
      if (x) this.api.voidRecord(r.id, x.text).subscribe({ next: () => this.reload('Record voided.'), error: e => this.toast.error(errorMessage(e)) });
    });
  }
}
