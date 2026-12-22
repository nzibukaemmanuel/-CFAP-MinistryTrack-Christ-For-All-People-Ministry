import { Pager, slicePage } from '../../shared/components/pager';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { AttendanceApi, Participation } from './attendance.api';

/** Attendance trends for a ministry. Member names appear only for people allowed to see individual data. */
@Component({
  selector: 'app-ministry-participation',
  imports: [Pager],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (p(); as d) {
      <div class="card p-5">
        <h3 class="font-semibold">Participation</h3>
        <dl class="mt-3 grid gap-4 text-sm sm:grid-cols-2 lg:grid-cols-4">
          <div><dt class="text-muted">Sessions</dt><dd class="text-xl font-bold">{{ d.sessions }}</dd></div>
          <div><dt class="text-muted">Average attendance</dt><dd class="text-xl font-bold">{{ d.averageAttendance }}</dd></div>
          <div><dt class="text-muted">First-timers</dt><dd class="text-xl font-bold">{{ d.firstTimers }}</dd></div>
          <div><dt class="text-muted">Average rating</dt><dd class="text-xl font-bold">{{ d.averageRating !== undefined ? d.averageRating + ' / 5' : 'n/a' }}</dd></div>
        </dl>
        <table class="mt-4 w-full text-left text-sm">
          <caption class="sr-only">Attendance by month</caption>
          <thead class="border-b border-line text-xs uppercase text-muted"><tr><th scope="col" class="py-2">Month</th><th scope="col">Sessions</th><th scope="col">Attendance</th><th scope="col">First-timers</th></tr></thead>
          <tbody>
            @for (m of monthRows(d.months); track m.month) { <tr class="border-b border-line last:border-0"><td class="py-2">{{ m.month }}</td><td>{{ m.sessions }}</td><td>{{ m.attendance }}</td><td>{{ m.firstTimers }}</td></tr> }
            @empty { <tr><td colspan="4" class="py-3 text-muted">No attendance recorded yet.</td></tr> }
          </tbody>
        </table>
        <div class="mt-2"><app-pager [page]="monthPage()" [total]="d.months.length" noun="month" (pageChange)="monthPage.set($event)" /></div>
        @if (d.canViewIndividual && d.members.length) {
          <h4 class="mt-4 text-sm font-semibold">Members by sessions attended</h4>
          <ul class="mt-2 grid gap-1 text-sm sm:grid-cols-2">@for (m of d.members; track m.userId) { <li class="flex justify-between"><span>{{ m.name }}</span><span>{{ m.sessionsAttended }}</span></li> }</ul>
        }
      </div>
    }`,
})
export class MinistryParticipation {
  readonly ministryId = input.required<string>();
  private readonly api = inject(AttendanceApi);
  protected readonly p = signal<Participation | null>(null);
  protected readonly monthPage = signal(0);
  protected monthRows<T>(all: T[]): T[] { return slicePage(all, this.monthPage()); }

  constructor() { effect(() => this.api.participation(this.ministryId()).subscribe({ next: d => this.p.set(d), error: () => this.p.set(null) })); }
}
