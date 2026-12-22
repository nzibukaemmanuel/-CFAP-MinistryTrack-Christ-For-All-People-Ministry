import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { merge } from 'rxjs';
import { PageResponse } from '../../core/models/api.models';
import { errorMessage } from '../../shared/util/errors';
import { REPORT_STATUS_CLASS, REPORT_STATUS_LABEL, ReportSummary, ReportsApi } from './reports.api';
import { ExportMenu } from '../exports/export-menu';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { PAGE_SIZE, Pager } from '../../shared/components/pager';

@Component({
  selector: 'app-reports-list',
  imports: [ReactiveFormsModule, RouterLink, DatePipe, ExportMenu, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div><h2 class="text-2xl font-bold">Reports</h2><p class="text-sm text-muted">Activity reports you wrote or are asked to review.</p></div>
        <app-export-menu dataset="reports" label="reports" />
      </div>
      <div class="card flex flex-wrap items-end gap-3 p-3">
        <div class="field"><label for="st">Status</label>
          <select id="st" class="input" [formControl]="status"><option value="">All</option>@for (s of statuses; track s[0]) { <option [value]="s[0]">{{ s[1] }}</option> }</select></div>
        <label class="flex items-center gap-2 pb-2 text-sm"><input type="checkbox" [formControl]="queue" /> Waiting for my review</label>
      </div>
      <div class="card overflow-x-auto">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Reports</caption>
          <thead class="border-b border-line text-xs uppercase text-muted"><tr>
            <th scope="col" class="p-3">Activity</th><th scope="col" class="p-3">Department</th><th scope="col" class="p-3">Version</th><th scope="col" class="p-3">Author</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3">Updated</th><th scope="col" class="p-3 text-right"><span class="sr-only">Actions</span></th></tr></thead>
          <tbody>
            @if (loading()) { @for (i of [1,2,3]; track i) { <tr><td colspan="7" class="p-3"><div class="skeleton h-6"></div></td></tr> } }
            @else if (error()) { <tr><td colspan="7" class="p-8 text-center text-danger" role="alert">{{ error() }} <button type="button" class="ml-2 underline" (click)="load()">Retry</button></td></tr> }
            @else if (page()?.items?.length === 0) { <tr><td colspan="7" class="p-10 text-center text-muted">No reports found.</td></tr> }
            @else {
              @for (r of page()?.items; track r.id) {
                <tr class="border-b border-line last:border-0 hover:bg-brand/5">
                  <td class="p-3"><a [routerLink]="['/reports', r.id]" class="font-medium text-brand hover:underline dark:text-white">{{ r.activityTitle }}</a></td>
                  <td class="p-3">{{ r.ministryName }}</td><td class="p-3">v{{ r.versionNo }}</td><td class="p-3">{{ r.author.name }}</td>
                  <td class="p-3"><span class="badge" [class]="cls[r.status]">{{ label[r.status] }}</span></td>
                  <td class="p-3 whitespace-nowrap">{{ r.updatedAt | date: 'medium' }}</td>
                                  <td class="p-3 text-right"><app-row-actions [items]="actions(r)" label="Actions for this report" /></td>
                </tr>
              }
            }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [total]="p.totalItems" noun="report" (pageChange)="go($event)" /> }
    </section>`,
})
export class ReportsList {
  protected actions(r: { id: string }): RowAction[] {
    return [{ label: 'Open', run: () => void this.router.navigate(['/reports', r.id]) }];
  }
  private readonly router = inject(Router);
  private readonly api = inject(ReportsApi);
  protected readonly label = REPORT_STATUS_LABEL;
  protected readonly cls = REPORT_STATUS_CLASS;
  protected readonly statuses = Object.entries(REPORT_STATUS_LABEL);
  protected readonly status = new FormControl('', { nonNullable: true });
  protected readonly queue = new FormControl(false, { nonNullable: true });
  protected readonly page = signal<PageResponse<ReportSummary> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  private pageIndex = 0;

  constructor() {
    merge(this.status.valueChanges, this.queue.valueChanges).pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(() => { this.pageIndex = 0; this.load(); });
    this.load();
  }

  protected go(p: number): void { this.pageIndex = p; this.load(); }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.list({ status: this.status.value, needsMyReview: this.queue.value, page: this.pageIndex, size: PAGE_SIZE }).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }
}
