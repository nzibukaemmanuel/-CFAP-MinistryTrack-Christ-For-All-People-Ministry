import { CurrencyPipe, DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { BrandingService } from '../../core/services/branding.service';
import { SystemStatusService } from '../../core/services/system-status.service';
import { Chart } from '../../shared/components/chart/chart';
import { errorMessage } from '../../shared/util/errors';
import { STATUS_LABEL } from '../activities/activities.api';
import { Dashboard, DashboardApi } from '../dashboard/dashboard.api';

/** Landing page: a dashboard of live figures limited to what the signed-in role may see, plus real system health. */
@Component({
  selector: 'app-overview',
  imports: [CurrencyPipe, DatePipe, RouterLink, Chart],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-6">
      <div class="flex flex-wrap items-end justify-between gap-3">
        <div><h2 class="text-2xl font-bold">Welcome to {{ branding.appName() }}</h2><p class="mt-1 text-muted">{{ branding.churchName() }}</p></div>
        <p class="text-sm" aria-live="polite">System:
          @switch (status()) { @case ('UP') { <span class="font-semibold text-success">operational</span> } @case ('DOWN') { <span class="font-semibold text-danger">unavailable</span> } @default { <span class="text-muted">checking…</span> } }</p>
      </div>

      @if (error()) { <p role="alert" class="text-danger">{{ error() }}</p> }
      @else if (d(); as d) {
        <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          @if (d.ministries !== undefined) { <div class="card p-4"><p class="text-sm text-muted">{{ d.scope === 'CHURCH' ? 'Active departments' : 'Departments you lead' }}</p><p class="text-3xl font-bold">{{ d.ministries }}</p></div> }
          @if (d.activeUsers !== undefined) { <div class="card p-4"><p class="text-sm text-muted">Active users</p><p class="text-3xl font-bold">{{ d.activeUsers }}</p></div> }
          @if (d.pending?.activitiesToApprove !== undefined) { <a routerLink="/activities" [queryParams]="{ status: 'SUBMITTED' }" class="card p-4 hover:bg-brand/5"><p class="text-sm text-muted">Activities awaiting approval</p><p class="text-3xl font-bold">{{ d.pending?.activitiesToApprove }}</p></a> }
          @if (d.pending?.reportsToReview !== undefined) { <a routerLink="/reports" class="card p-4 hover:bg-brand/5"><p class="text-sm text-muted">Reports awaiting review</p><p class="text-3xl font-bold">{{ d.pending?.reportsToReview }}</p></a> }
          @if (d.pending?.budgetsToDecide !== undefined) { <a routerLink="/budgets" class="card p-4 hover:bg-brand/5"><p class="text-sm text-muted">Budgets awaiting a decision</p><p class="text-3xl font-bold">{{ d.pending?.budgetsToDecide }}</p></a> }
          @if (d.finance; as f) {
            <div class="card p-4"><p class="text-sm text-muted">Approved budget</p><p class="text-2xl font-bold">{{ f.approved | currency: d.currency : 'symbol-narrow' : '1.0-0' }}</p></div>
            <div class="card p-4"><p class="text-sm text-muted">Spent</p><p class="text-2xl font-bold">{{ f.spent | currency: d.currency : 'symbol-narrow' : '1.0-0' }}</p><p class="text-xs" [class.text-danger]="f.remaining < 0">{{ f.remaining | currency: d.currency : 'symbol-narrow' : '1.0-0' }} remaining</p></div>
          }
        </div>

        <div class="grid gap-5 lg:grid-cols-2">
          @if (statusChart(); as c) {
            <div class="card p-4"><h3 class="font-semibold">Activities by status</h3>
              <app-chart [option]="c" label="Bar chart of activities by status" />
              <ul class="sr-only">@for (s of statusRows(); track s[0]) { <li>{{ s[0] }}: {{ s[1] }}</li> }</ul></div>
          }
          @if (trendChart(); as c) {
            <div class="card p-4"><h3 class="font-semibold">Attendance, last 6 months</h3>
              <app-chart [option]="c" label="Line chart of monthly attendance for the last six months" />
              <ul class="sr-only">@for (p of d.attendanceTrend; track p.month) { <li>{{ p.month }}: {{ p.attendance }}</li> }</ul></div>
          }
          <div class="card lg:col-span-2">
            <h3 class="border-b border-line p-4 font-semibold">{{ d.scope === 'PERSONAL' ? 'Your upcoming activities' : 'Upcoming activities' }}</h3>
            <ul class="divide-y divide-line text-sm">
              @for (u of d.upcoming; track u.id) {
                <li class="flex flex-wrap items-center justify-between gap-2 p-3"><a [routerLink]="['/activities', u.id]" class="font-medium text-brand hover:underline dark:text-white">{{ u.title }}</a>
                  <span class="text-muted">{{ u.ministryName }} · {{ u.startAt | date: 'medium' }}</span></li>
              } @empty { <li class="p-4 text-muted">Nothing is scheduled.</li> }
            </ul>
          </div>
        </div>
      } @else { <div class="skeleton h-40"></div> }
    </section>`,
})
export class Overview {
  protected readonly branding = inject(BrandingService);
  protected readonly status = toSignal(inject(SystemStatusService).apiStatus());
  protected readonly d = signal<Dashboard | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly statusRows = computed(() => Object.entries(this.d()?.activitiesByStatus ?? {}).map(([k, v]) => [STATUS_LABEL[k as keyof typeof STATUS_LABEL] ?? k, v] as const));

  protected readonly statusChart = computed(() => {
    const rows = this.statusRows();
    if (!rows.length) return null;
    return { tooltip: { trigger: 'axis' }, grid: { left: 40, right: 16, top: 16, bottom: 56 }, xAxis: { type: 'category', data: rows.map(r => r[0]), axisLabel: { interval: 0, rotate: 30 } },
      yAxis: { type: 'value', minInterval: 1 }, series: [{ type: 'bar', data: rows.map(r => r[1]), itemStyle: { color: '#1D3461' } }] };
  });

  protected readonly trendChart = computed(() => {
    const t = this.d()?.attendanceTrend;
    if (!t) return null;
    return { tooltip: { trigger: 'axis' }, grid: { left: 40, right: 16, top: 16, bottom: 28 }, xAxis: { type: 'category', data: t.map(p => p.month) },
      yAxis: { type: 'value', minInterval: 1 }, series: [{ type: 'line', smooth: true, data: t.map(p => p.attendance), itemStyle: { color: '#B8892F' } }] };
  });

  constructor() {
    inject(DashboardApi).get().subscribe({ next: d => this.d.set(d), error: e => this.error.set(errorMessage(e)) });
  }
}
