import { CurrencyPipe, DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { PageResponse } from '../../core/models/api.models';
import { errorMessage } from '../../shared/util/errors';
import { BUDGET_STATUS_CLASS, BUDGET_STATUS_LABEL, Budget, FinanceApi } from './finance.api';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { PAGE_SIZE, Pager } from '../../shared/components/pager';

/** Budget requests for the people who decide them. Open a request's activity to approve or reject it. */
@Component({
  selector: 'app-budgets-list',
  imports: [ReactiveFormsModule, RouterLink, DatePipe, CurrencyPipe, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-4">
      <div><h2 class="text-2xl font-bold">Budgets</h2><p class="text-sm text-muted">Budget requests across all departments.</p></div>
      <div class="card flex flex-wrap items-end gap-3 p-3">
        <div class="field"><label for="bs">Status</label>
          <select id="bs" class="input" [formControl]="status"><option value="">All</option>@for (s of statuses; track s[0]) { <option [value]="s[0]">{{ s[1] }}</option> }</select></div>
      </div>
      <div class="card overflow-x-auto">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Budget requests</caption>
          <thead class="border-b border-line text-xs uppercase text-muted"><tr>
            <th scope="col" class="p-3">Activity</th><th scope="col" class="p-3">Department</th><th scope="col" class="p-3 text-right">Requested</th>
            <th scope="col" class="p-3 text-right">Approved</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3">Requested on</th><th scope="col" class="p-3 text-right"><span class="sr-only">Actions</span></th></tr></thead>
          <tbody>
            @if (loading()) { @for (i of [1,2,3]; track i) { <tr><td colspan="7" class="p-3"><div class="skeleton h-6"></div></td></tr> } }
            @else if (error()) { <tr><td colspan="7" class="p-8 text-center text-danger" role="alert">{{ error() }} <button type="button" class="ml-2 underline" (click)="load()">Retry</button></td></tr> }
            @else if (page()?.items?.length === 0) { <tr><td colspan="7" class="p-10 text-center text-muted">No budget requests found.</td></tr> }
            @else {
              @for (b of page()?.items; track b.id) {
                <tr class="border-b border-line last:border-0 hover:bg-brand/5">
                  <td class="p-3"><a [routerLink]="['/activities', b.activityId]" class="font-medium text-brand hover:underline dark:text-white">{{ b.activityTitle }}</a></td>
                  <td class="p-3">{{ b.ministryName }}</td>
                  <td class="p-3 text-right">{{ b.requestedAmount | currency: currency : 'symbol-narrow' : '1.0-2' }}</td>
                  <td class="p-3 text-right">@if (b.approvedAmount !== undefined && b.approvedAmount !== null) { {{ b.approvedAmount | currency: currency : 'symbol-narrow' : '1.0-2' }} } @else { <span class="text-muted">-</span> }</td>
                  <td class="p-3"><span class="badge" [class]="cls[b.status]">{{ label[b.status] }}</span></td>
                  <td class="p-3 whitespace-nowrap">{{ b.createdAt | date: 'medium' }}</td>
                                  <td class="p-3 text-right"><app-row-actions [items]="actions(b)" label="Actions for this budget request" /></td>
                </tr>
              }
            }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [total]="p.totalItems" noun="request" (pageChange)="go($event)" /> }
    </section>`,
})
export class BudgetsList {
  protected actions(b: { activityId: string }): RowAction[] {
    return [{ label: 'Open', run: () => void this.router.navigate(['/activities', b.activityId]) }];
  }
  private readonly router = inject(Router);
  private readonly api = inject(FinanceApi);
  protected readonly label = BUDGET_STATUS_LABEL;
  protected readonly cls = BUDGET_STATUS_CLASS;
  protected readonly statuses = Object.entries(BUDGET_STATUS_LABEL);
  protected readonly status = new FormControl('SUBMITTED', { nonNullable: true });
  protected readonly page = signal<PageResponse<Budget> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected currency = 'RWF';
  private pageNo = 0;

  constructor() {
    this.status.valueChanges.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(() => { this.pageNo = 0; this.load(); });
    this.load();
  }

  protected go(p: number): void { this.pageNo = p; this.load(); }

  protected load(): void {
    this.loading.set(true);
    this.api.budgets({ status: this.status.value, page: this.pageNo, size: PAGE_SIZE }).subscribe({
      next: p => { this.page.set(p); this.error.set(null); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }
}
