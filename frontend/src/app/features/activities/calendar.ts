import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { errorMessage } from '../../shared/util/errors';
import { MinistriesApi, Ministry } from '../ministries/ministries.api';
import { ActivitiesApi, CalendarEvent, STATUS_LABEL } from './activities.api';

interface Day { date: Date; inMonth: boolean; today: boolean; events: CalendarEvent[]; }

/** Month calendar of the activities the caller may see (the server filters by visibility). */
@Component({
  selector: 'app-activity-calendar',
  imports: [ReactiveFormsModule, RouterLink, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div><h2 class="text-2xl font-bold">Calendar</h2><p class="text-sm text-muted">Scheduled department activities.</p></div>
        <a routerLink="/activities" class="btn-ghost">List view</a>
      </div>
      <div class="card flex flex-wrap items-end justify-between gap-3 p-3">
        <div class="flex items-center gap-2">
          <button type="button" class="btn-ghost" (click)="shift(-1)" aria-label="Previous month">&larr;</button>
          <h3 class="min-w-40 text-center font-semibold" aria-live="polite">{{ cursor() | date: 'MMMM y' }}</h3>
          <button type="button" class="btn-ghost" (click)="shift(1)" aria-label="Next month">&rarr;</button>
          <button type="button" class="btn-ghost" (click)="today()">Today</button>
        </div>
        <div class="field"><label for="cal-min">Department</label>
          <select id="cal-min" class="input" [formControl]="ministry"><option value="">All</option>@for (m of ministries(); track m.id) { <option [value]="m.id">{{ m.name }}</option> }</select></div>
      </div>
      @if (error()) { <div class="card p-4 text-danger" role="alert">{{ error() }}</div> }
      <div class="card overflow-hidden" [class.opacity-60]="loading()">
        <div class="grid grid-cols-7 border-b border-line bg-brand/5 text-center text-xs font-semibold uppercase text-muted" aria-hidden="true">
          @for (d of weekdays; track d) { <div class="p-2">{{ d }}</div> }
        </div>
        <div class="grid grid-cols-7">
          @for (d of days(); track d.date.getTime()) {
            <div class="min-h-24 border-b border-r border-line p-1.5 text-xs" [class.bg-brand/5]="!d.inMonth" [class.text-muted]="!d.inMonth">
              <div class="mb-1 flex justify-end"><span [class]="d.today ? 'rounded-full bg-brand px-1.5 py-0.5 font-semibold text-white' : ''" [attr.aria-label]="d.date | date: 'fullDate'">{{ d.date.getDate() }}</span></div>
              @for (e of d.events.slice(0, 3); track e.id) {
                <a [routerLink]="['/activities', e.id]" class="mb-0.5 block truncate rounded px-1 py-0.5 text-white hover:brightness-110"
                   [class]="e.status === 'CANCELLED' ? 'bg-muted line-through' : e.status === 'DELAYED' ? 'bg-danger' : e.status === 'COMPLETED' ? 'bg-success' : 'bg-brand'"
                   [title]="e.title + ' (' + e.ministryName + ') - ' + labels[e.status]">{{ e.title }}</a>
              }
              @if (d.events.length > 3) { <span class="text-muted">+{{ d.events.length - 3 }} more</span> }
            </div>
          }
        </div>
      </div>
      @if (!loading() && !error() && events().length === 0) { <p class="text-center text-sm text-muted">No activities this month.</p> }
    </section>`,
})
export class ActivityCalendar {
  private readonly api = inject(ActivitiesApi);
  protected readonly weekdays = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
  protected readonly labels = STATUS_LABEL;
  protected readonly ministry = new FormControl('', { nonNullable: true });
  protected readonly ministries = signal<Ministry[]>([]);
  protected readonly cursor = signal(this.startOfMonth(new Date()));
  protected readonly events = signal<CalendarEvent[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);

  /** Six-week grid starting on Monday. */
  protected readonly days = computed<Day[]>(() => {
    const first = this.cursor();
    const gridStart = new Date(first);
    gridStart.setDate(first.getDate() - ((first.getDay() + 6) % 7));
    const todayKey = new Date().toDateString();
    return Array.from({ length: 42 }, (_, i) => {
      const date = new Date(gridStart);
      date.setDate(gridStart.getDate() + i);
      const dayStart = new Date(date); dayStart.setHours(0, 0, 0, 0);
      const dayEnd = new Date(dayStart); dayEnd.setDate(dayEnd.getDate() + 1);
      return {
        date, inMonth: date.getMonth() === first.getMonth(), today: date.toDateString() === todayKey,
        events: this.events().filter(e => new Date(e.startAt) < dayEnd && new Date(e.endAt) > dayStart),
      };
    });
  });

  constructor() {
    inject(MinistriesApi).list({ page: 0, size: 100 }).subscribe({ next: p => this.ministries.set(p.items), error: () => this.ministries.set([]) });
    this.ministry.valueChanges.subscribe(() => this.load());
    this.load();
  }

  private startOfMonth(d: Date): Date { return new Date(d.getFullYear(), d.getMonth(), 1); }
  protected shift(n: number): void { const c = this.cursor(); this.cursor.set(new Date(c.getFullYear(), c.getMonth() + n, 1)); this.load(); }
  protected today(): void { this.cursor.set(this.startOfMonth(new Date())); this.load(); }

  private load(): void {
    const days = this.days();
    const from = new Date(days[0].date); from.setHours(0, 0, 0, 0);
    const to = new Date(days[41].date); to.setHours(23, 59, 59, 999);
    this.loading.set(true);
    this.error.set(null);
    this.api.calendar(from, to, this.ministry.value || undefined).subscribe({
      next: e => { this.events.set(e); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }
}
