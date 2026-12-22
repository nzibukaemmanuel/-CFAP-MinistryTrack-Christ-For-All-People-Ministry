import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { PageResponse } from '../../core/models/api.models';
import { ToastService } from '../../core/services/toast.service';
import { PAGE_SIZE, Pager } from '../../shared/components/pager';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { errorMessage } from '../../shared/util/errors';
import { EngagementApi, Prayer } from '../portal/engagement.api';
import { ReasonDialog } from '../portal/reason-dialog';

const STATUSES: [string, string][] = [['', 'All'], ['NEW', 'New'], ['PRAYING', 'Being prayed for'], ['FOLLOWED_UP', 'Followed up'], ['CLOSED', 'Closed']];

/** Prayer requests from the public portal, for the prayer team only. */
@Component({
  selector: 'app-prayer-page',
  imports: [DatePipe, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-5xl space-y-4">
      <div><h2 class="text-2xl font-bold">Prayer requests</h2>
        <p class="text-sm text-muted">Sent from the public portal. Treat these in confidence. Closing a request removes the person's contact details.</p></div>
      <div role="tablist" class="flex flex-wrap gap-1 border-b border-line">
        @for (s of statuses; track s[0]) {
          <button type="button" role="tab" [attr.aria-selected]="status() === s[0]" (click)="switchStatus(s[0])"
                  class="-mb-px border-b-2 px-4 py-2 text-sm" [class.border-brand]="status() === s[0]" [class.font-semibold]="status() === s[0]" [class.border-transparent]="status() !== s[0]">{{ s[1] }}</button>
        }
      </div>
      @if (error()) { <p role="alert" class="text-sm text-danger">{{ error() }}</p> }
      <div class="card overflow-x-auto">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Prayer requests</caption>
          <thead><tr class="border-b border-line text-xs uppercase text-muted"><th scope="col" class="p-3">Request</th><th scope="col" class="p-3">From</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3">Received</th><th scope="col" class="p-3 text-right">Actions</th></tr></thead>
          <tbody>
            @for (p of page()?.items; track p.id) {
              <tr class="border-b border-line align-top last:border-0">
                <td class="max-w-md p-3"><p class="whitespace-pre-line">{{ p.request }}</p>@if (p.note) { <p class="mt-1 text-xs text-muted">Note: {{ p.note }}@if (p.handledBy) { ({{ p.handledBy }}) }</p> }</td>
                <td class="p-3">{{ p.name || 'Anonymous' }}@if (p.contact) { <div class="text-xs text-muted">{{ p.contact }}</div> }</td>
                <td class="p-3"><span class="badge">{{ label(p.status) }}</span></td>
                <td class="p-3 whitespace-nowrap">{{ p.createdAt | date: 'mediumDate' }}</td>
                <td class="p-3 text-right"><app-row-actions [items]="actions(p)" [label]="'Actions for prayer request from ' + (p.name || 'anonymous')" /></td>
              </tr>
            } @empty { <tr><td colspan="5" class="p-6 text-center text-muted">No prayer requests here.</td></tr> }
          </tbody>
        </table>
        @if (page(); as p) { <div class="border-t border-line p-3"><app-pager [page]="p.page" [total]="p.totalItems" noun="request" (pageChange)="go($event)" /></div> }
      </div>
    </section>`,
})
export class PrayerPage {
  private readonly api = inject(EngagementApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);
  protected readonly statuses = STATUSES;
  protected readonly status = signal('NEW');
  protected readonly page = signal<PageResponse<Prayer> | null>(null);
  protected readonly error = signal<string | null>(null);
  private pageNo = 0;

  constructor() { this.load(); }

  protected label(s: string): string { return STATUSES.find(x => x[0] === s)?.[1] ?? s; }
  protected switchStatus(s: string): void { this.status.set(s); this.pageNo = 0; this.load(); }
  protected go(p: number): void { this.pageNo = p; this.load(); }

  protected actions(p: Prayer): RowAction[] {
    return [
      { label: 'Mark as being prayed for', hidden: p.status === 'PRAYING' || p.status === 'CLOSED', run: () => this.set(p, 'PRAYING') },
      { label: 'Mark as followed up', hidden: p.status === 'FOLLOWED_UP' || p.status === 'CLOSED', run: () => this.set(p, 'FOLLOWED_UP') },
      { label: 'Close and remove contact', danger: true, hidden: p.status === 'CLOSED', run: () => this.set(p, 'CLOSED') },
    ];
  }

  private set(p: Prayer, status: string): void {
    this.dialog.open(ReasonDialog, { data: { title: status === 'CLOSED' ? 'Close this request' : 'Update this request', label: 'Note for the team (optional)', confirm: 'Save', required: false }, width: '440px', autoFocus: 'dialog' })
      .afterClosed().subscribe((note: string | undefined) => {
        if (note === undefined) return;
        this.api.handlePrayer(p.id, status, note).subscribe({ next: () => { this.toast.success('Saved.'); this.load(); }, error: e => this.toast.error(errorMessage(e)) });
      });
  }

  private load(): void {
    this.error.set(null);
    this.api.prayers(this.status(), this.pageNo, PAGE_SIZE).subscribe({ next: r => this.page.set(r), error: e => this.error.set(errorMessage(e)) });
  }
}
