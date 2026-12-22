import { CurrencyPipe, DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { BrandingService } from '../../core/services/branding.service';
import { SystemStatusService } from '../../core/services/system-status.service';
import { Chart } from '../../shared/components/chart/chart';
import { errorMessage } from '../../shared/util/errors';
import { ActivityStatus, STATUS_CLASS, STATUS_LABEL } from '../activities/activities.api';
import { Change, Dashboard, DashboardApi } from '../dashboard/dashboard.api';

/** The colour of each status in the chart matches its badge elsewhere in the system. */
const STATUS_COLOUR: Record<string, string> = {
  DRAFT: '#94a3b8', SUBMITTED: '#b45309', APPROVED: '#1D3461', IN_PROGRESS: '#15803d', COMPLETED: '#0f766e', DELAYED: '#c2410c', CANCELLED: '#b91c1c',
};

interface Delta { text: string; tone: 'good' | 'bad' | 'flat'; arrow: string; }

/** This month against last month in plain words; `more` is the direction that counts as good. */
export function describeChange(c: Change | undefined, unit: string): Delta | null {
  if (!c) return null;
  const diff = c.current - c.previous;
  if (c.previous === 0 && c.current === 0) return { text: `No ${unit} this month or last`, tone: 'flat', arrow: '' };
  if (diff === 0) return { text: `Same as last month (${c.previous})`, tone: 'flat', arrow: '=' };
  if (c.previous === 0) return { text: `${c.current} this month, none last month`, tone: 'good', arrow: '▲' };
  const pct = Math.round(Math.abs(diff) / c.previous * 100);
  return diff > 0 ? { text: `${diff} more than last month (+${pct}%)`, tone: 'good', arrow: '▲' } : { text: `${-diff} fewer than last month (-${pct}%)`, tone: 'bad', arrow: '▼' };
}

/** Landing page: what needs you first, then live figures limited to what the signed-in role may see, plus real system health. */
@Component({
  selector: 'app-overview',
  imports: [CurrencyPipe, DatePipe, RouterLink, Chart],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-6">
      <div class="flex flex-wrap items-end justify-between gap-3">
        <div><h2 class="text-2xl font-bold">{{ greeting() }}</h2>
          <p class="mt-1 text-muted">{{ branding.appName() }} · {{ branding.churchName() }} · {{ today | date: 'fullDate' }}</p></div>
        <p class="rounded-full border border-line px-3 py-1 text-sm" aria-live="polite">System:
          @switch (status()) { @case ('UP') { <span class="font-semibold text-success">operational</span> } @case ('DOWN') { <span class="font-semibold text-danger">unavailable</span> } @default { <span class="text-muted">checking…</span> } }</p>
      </div>

      @if (error()) { <p role="alert" class="text-danger">{{ error() }}</p> }
      @else if (d(); as d) {
        <!-- 1. what needs this person, in one place -->
        <div class="card border-l-4 border-l-accent p-4" aria-labelledby="attn-h">
          <h3 id="attn-h" class="font-semibold">Needs your attention</h3>
          @if (d.attention?.length) {
            <ul class="mt-2 divide-y divide-line">
              @for (a of d.attention; track a.key) {
                <li><a [routerLink]="linkPath(a.link)" [queryParams]="linkQuery(a.link)" class="flex items-center justify-between gap-3 rounded-lg px-2 py-2.5 hover:bg-brand/5">
                  <span>{{ a.label }}</span><span class="badge bg-accent/20 text-ink dark:text-white" [attr.aria-label]="a.count + ' items'">{{ a.count }}</span></a></li>
              }
            </ul>
          } @else { <p class="mt-1 text-sm text-muted"><span class="mr-1 text-success" aria-hidden="true">✔</span>You are all caught up. Nothing is waiting for you.</p> }
        </div>

        <!-- 2. the numbers, each with something to compare it to -->
        <div class="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-4">
          @if (d.ministries !== undefined) { <div class="card p-4"><p class="text-sm text-muted">{{ d.scope === 'CHURCH' ? 'Active departments' : 'Departments you lead' }}</p><p class="text-3xl font-bold">{{ d.ministries }}</p></div> }
          @if (d.activeUsers !== undefined) { <div class="card p-4"><p class="text-sm text-muted">Active users</p><p class="text-3xl font-bold">{{ d.activeUsers }}</p></div> }
          @if (d.pending?.activitiesToApprove !== undefined) { <a routerLink="/activities" [queryParams]="{ status: 'SUBMITTED' }" class="card p-4 hover:bg-brand/5"><p class="text-sm text-muted">Activities awaiting approval</p><p class="text-3xl font-bold">{{ d.pending?.activitiesToApprove }}</p></a> }
          @if (d.pending?.reportsToReview !== undefined) { <a routerLink="/reports" class="card p-4 hover:bg-brand/5"><p class="text-sm text-muted">Reports awaiting review</p><p class="text-3xl font-bold">{{ d.pending?.reportsToReview }}</p></a> }
          @if (d.pending?.budgetsToDecide !== undefined) { <a routerLink="/budgets" class="card p-4 hover:bg-brand/5"><p class="text-sm text-muted">Budgets awaiting a decision</p><p class="text-3xl font-bold">{{ d.pending?.budgetsToDecide }}</p></a> }
          @if (completedDelta(); as c) {
            <div class="card p-4"><p class="text-sm text-muted">Activities completed this month</p><p class="text-3xl font-bold">{{ d.trends?.activitiesCompleted?.current }}</p>
              <p class="mt-1 text-xs" [class]="toneClass(c.tone)"><span aria-hidden="true">{{ c.arrow }}</span> {{ c.text }}</p></div>
          }
          @if (attendanceDelta(); as c) {
            <div class="card p-4"><p class="text-sm text-muted">Attendance this month</p><p class="text-3xl font-bold">{{ d.trends?.attendance?.current }}</p>
              <p class="mt-1 text-xs" [class]="toneClass(c.tone)"><span aria-hidden="true">{{ c.arrow }}</span> {{ c.text }}</p></div>
          }
          @if (d.finance; as f) {
            <div class="card p-4"><p class="text-sm text-muted">Approved budget</p><p class="text-2xl font-bold">{{ f.approved | currency: d.currency : 'symbol-narrow' : '1.0-0' }}</p></div>
            <div class="card p-4"><p class="text-sm text-muted">Spent</p><p class="text-2xl font-bold">{{ f.spent | currency: d.currency : 'symbol-narrow' : '1.0-0' }}</p>
              <div class="mt-2 h-1.5 overflow-hidden rounded-full bg-line" role="img" [attr.aria-label]="spentPercent() + '% of the approved budget is spent'"><div class="h-full rounded-full" [class]="f.remaining < 0 ? 'bg-danger' : 'bg-brand'" [style.width.%]="spentPercent()"></div></div>
              <p class="mt-1 text-xs" [class.text-danger]="f.remaining < 0">{{ f.remaining | currency: d.currency : 'symbol-narrow' : '1.0-0' }} remaining</p></div>
          }
        </div>

        <!-- 3. security health, for administrators -->
        @if (d.security; as s) {
          <div class="card p-4" aria-labelledby="sec-h">
            <div class="flex flex-wrap items-center justify-between gap-2"><h3 id="sec-h" class="font-semibold">Account security</h3><a routerLink="/settings" class="text-sm text-brand underline dark:text-white">Settings</a></div>
            <div class="mt-3 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <div class="sm:col-span-2"><p class="text-sm text-muted">Accounts with two-step sign-in</p>
                <p class="text-2xl font-bold">{{ twoStepPercent() }}% <span class="text-sm font-normal text-muted">({{ s.twoStepAccounts }} of {{ s.activeAccounts }})</span></p>
                <div class="mt-2 h-2 overflow-hidden rounded-full bg-line" role="img" [attr.aria-label]="twoStepPercent() + '% of active accounts use two-step sign-in'"><div class="h-full rounded-full bg-success" [style.width.%]="twoStepPercent()"></div></div>
                <p class="mt-1 text-xs text-muted">{{ s.twoStepRequired ? 'Required for everyone.' : 'Optional for now. You can require it in Settings.' }}</p></div>
              <div><p class="text-sm text-muted">Failed sign-ins, last 7 days</p><p class="text-2xl font-bold">{{ s.failedSignIns7Days }}</p></div>
              <div><p class="text-sm text-muted">Locked accounts</p><p class="text-2xl font-bold" [class.text-warning]="s.lockedAccounts > 0">{{ s.lockedAccounts }}</p></div>
              <div><p class="text-sm text-muted">Demo accounts still active</p><p class="text-2xl font-bold" [class.text-warning]="s.demoAccountsActive > 0">{{ s.demoAccountsActive }}</p>
                @if (s.demoAccountsActive > 0) { <p class="text-xs text-warning">Disable these before real members use the system.</p> }</div>
              <div><p class="text-sm text-muted">Never signed in</p><p class="text-2xl font-bold">{{ s.neverSignedIn }}</p></div>
            </div>
          </div>
        }

        <!-- 4. portal and engagement -->
        @if (d.portal; as p) {
          <div class="card p-4" aria-labelledby="portal-h">
            <div class="flex flex-wrap items-center justify-between gap-2"><h3 id="portal-h" class="font-semibold">Members portal</h3><a routerLink="/portal-admin" class="text-sm text-brand underline dark:text-white">Manage posts</a></div>
            <div class="mt-3 grid grid-cols-2 gap-4 lg:grid-cols-4">
              <div><p class="text-sm text-muted">Posts published, last 30 days</p><p class="text-2xl font-bold">{{ p.publishedLast30Days }}</p></div>
              <div><p class="text-sm text-muted">Upcoming events shown</p><p class="text-2xl font-bold">{{ p.upcomingEvents }}</p></div>
              <div><p class="text-sm text-muted">Live right now</p><p class="text-2xl font-bold" [class.text-danger]="p.liveNow > 0">{{ p.liveNow }}</p></div>
              <div><p class="text-sm text-muted">Posts to review</p><p class="text-2xl font-bold" [class.text-warning]="p.awaitingReview > 0">{{ p.awaitingReview }}</p></div>
            </div>
          </div>
        }

        <div class="grid gap-5 lg:grid-cols-2">
          @if (statusChart(); as c) {
            <div class="card p-4"><h3 class="font-semibold">Activities by status</h3>
              <app-chart [option]="c" label="Bar chart of activities by status" />
              <ul class="sr-only">@for (s of statusRows(); track s[0]) { <li>{{ s[1] }}: {{ s[2] }}</li> }</ul></div>
          }
          @if (trendChart(); as c) {
            <div class="card p-4"><h3 class="font-semibold">Attendance, last 6 months</h3>
              <app-chart [option]="c" label="Line chart of monthly attendance for the last six months" />
              <ul class="sr-only">@for (p of d.attendanceTrend; track p.month) { <li>{{ p.month }}: {{ p.attendance }}</li> }</ul></div>
          }

          <!-- 5. which departments are active, which have gone quiet -->
          @if (d.departments?.length) {
            <div class="card p-4"><h3 class="font-semibold">Most active departments</h3><p class="text-xs text-muted">Activities in the last 90 days</p>
              <ul class="mt-3 space-y-2.5">
                @for (x of activeDepartments(); track x.id) {
                  <li><div class="flex items-center justify-between gap-2 text-sm"><span class="truncate">{{ x.name }}</span><span class="font-semibold">{{ x.activitiesLast90Days }}</span></div>
                    <div class="mt-1 h-1.5 overflow-hidden rounded-full bg-line" aria-hidden="true"><div class="h-full rounded-full bg-brand" [style.width.%]="barWidth(x.activitiesLast90Days)"></div></div></li>
                } @empty { <li class="text-sm text-muted">No department has had activities in the last 90 days.</li> }
              </ul></div>
            <div class="card p-4"><h3 class="font-semibold">Gone quiet</h3><p class="text-xs text-muted">No activity in the last 90 days</p>
              <ul class="mt-3 divide-y divide-line text-sm">
                @for (x of quietDepartments(); track x.id) {
                  <li class="flex flex-wrap items-center justify-between gap-2 py-2"><span>{{ x.name }}</span>
                    <span class="text-xs text-muted">{{ x.lastActivityAt ? 'Last activity ' + (x.lastActivityAt | date: 'mediumDate') : 'No activity yet' }}</span></li>
                } @empty { <li class="py-2 text-muted"><span class="mr-1 text-success" aria-hidden="true">✔</span>Every department has been active.</li> }
              </ul></div>
          }

          <div class="card lg:col-span-2">
            <h3 class="border-b border-line p-4 font-semibold">{{ d.scope === 'PERSONAL' ? 'Your upcoming activities' : 'Upcoming activities' }}</h3>
            <ul class="divide-y divide-line text-sm">
              @for (u of d.upcoming; track u.id) {
                <li class="flex flex-wrap items-center justify-between gap-2 p-3"><a [routerLink]="['/activities', u.id]" class="font-medium text-brand hover:underline dark:text-white">{{ u.title }}</a>
                  <span class="flex flex-wrap items-center gap-2 text-muted">{{ u.ministryName }} · {{ u.startAt | date: 'medium' }}
                    <span class="badge" [class]="statusClass(u.status)">{{ statusLabel(u.status) }}</span></span></li>
              } @empty { <li class="p-4 text-muted">Nothing is scheduled.</li> }
            </ul>
          </div>
        </div>
      } @else { <div class="skeleton h-40"></div> }
    </section>`,
})
export class Overview {
  protected readonly branding = inject(BrandingService);
  private readonly auth = inject(AuthService);
  protected readonly status = toSignal(inject(SystemStatusService).apiStatus());
  protected readonly d = signal<Dashboard | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly today = new Date();

  protected readonly greeting = computed(() => {
    const h = this.today.getHours();
    const part = h < 12 ? 'Good morning' : h < 18 ? 'Good afternoon' : 'Good evening';
    const name = this.auth.user()?.firstName;
    return name ? `${part}, ${name}` : part;
  });

  /** key, label, count */
  protected readonly statusRows = computed(() => Object.entries(this.d()?.activitiesByStatus ?? {})
    .map(([k, v]) => [k, STATUS_LABEL[k as ActivityStatus] ?? k, v] as const));

  protected readonly completedDelta = computed(() => describeChange(this.d()?.trends?.activitiesCompleted, 'completed activities'));
  protected readonly attendanceDelta = computed(() => describeChange(this.d()?.trends?.attendance, 'attendance'));
  protected readonly spentPercent = computed(() => {
    const f = this.d()?.finance;
    return f && f.approved > 0 ? Math.min(100, Math.round(f.spent / f.approved * 100)) : 0;
  });
  protected readonly twoStepPercent = computed(() => {
    const s = this.d()?.security;
    return s && s.activeAccounts > 0 ? Math.round(s.twoStepAccounts / s.activeAccounts * 100) : 0;
  });
  protected readonly activeDepartments = computed(() => (this.d()?.departments ?? []).filter(x => x.activitiesLast90Days > 0).slice(0, 5));
  protected readonly quietDepartments = computed(() => (this.d()?.departments ?? []).filter(x => x.activitiesLast90Days === 0).slice(0, 8));
  private readonly topCount = computed(() => Math.max(1, ...(this.d()?.departments ?? []).map(x => x.activitiesLast90Days)));

  /** The server gives one address such as "/activities?status=SUBMITTED"; the router wants the path and the query apart. */
  protected linkPath(link: string): string { return link.split('?')[0]; }
  protected linkQuery(link: string): Record<string, string> { return Object.fromEntries(new URLSearchParams(link.split('?')[1] ?? '')); }
  protected barWidth(n: number): number { return Math.round(n / this.topCount() * 100); }
  protected toneClass(t: 'good' | 'bad' | 'flat'): string { return t === 'good' ? 'text-success' : t === 'bad' ? 'text-danger' : 'text-muted'; }
  protected statusLabel(s: string): string { return STATUS_LABEL[s as ActivityStatus] ?? s; }
  protected statusClass(s: string): string { return STATUS_CLASS[s as ActivityStatus] ?? 'bg-muted/20 text-muted'; }

  protected readonly statusChart = computed(() => {
    const rows = this.statusRows();
    if (!rows.length) return null;
    return { tooltip: { trigger: 'axis' }, grid: { left: 40, right: 16, top: 16, bottom: 56 }, xAxis: { type: 'category', data: rows.map(r => r[1]), axisLabel: { interval: 0, rotate: 30 } },
      yAxis: { type: 'value', minInterval: 1 }, series: [{ type: 'bar', data: rows.map(r => ({ value: r[2], itemStyle: { color: STATUS_COLOUR[r[0]] ?? '#1D3461' } })) }] };
  });

  protected readonly trendChart = computed(() => {
    const t = this.d()?.attendanceTrend;
    if (!t) return null;
    return { tooltip: { trigger: 'axis' }, grid: { left: 40, right: 16, top: 16, bottom: 28 }, xAxis: { type: 'category', data: t.map(p => p.month) },
      yAxis: { type: 'value', minInterval: 1 }, series: [{ type: 'line', smooth: true, data: t.map(p => p.attendance), itemStyle: { color: '#B8892F' }, areaStyle: { opacity: 0.12 } }] };
  });

  constructor() {
    inject(DashboardApi).get().subscribe({ next: d => this.d.set(d), error: e => this.error.set(errorMessage(e)) });
  }
}
