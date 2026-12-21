import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { ApiResponse } from '../../core/models/api.models';
import { errorMessage } from '../../shared/util/errors';
import { ObjectiveSummary } from '../objectives/objectives.api';

export interface Performance {
  ministryId: string; ministryName: string; activitiesTotal: number; activitiesByStatus: Record<string, number>; completionRate?: number;
  reportsByStatus: Record<string, number>; objectives: ObjectiveSummary[]; objectiveProgress?: number; recentlyCompleted: { id: string; title: string; completedAt: string }[];
}

/** Performance figures computed by the server from activity, report and objective records. Shown to the ministry leader and church leadership. */
@Component({
  selector: 'app-ministry-performance',
  imports: [RouterLink, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="card p-5">
      <h3 class="font-semibold">Performance</h3>
      @if (loading()) { <div class="skeleton mt-3 h-24"></div> }
      @else if (error()) { <p class="mt-3 text-sm text-danger" role="alert">{{ error() }}</p> }
      @else if (p(); as d) {
        <dl class="mt-3 grid gap-4 text-sm sm:grid-cols-2 lg:grid-cols-4">
          <div><dt class="text-muted">Activities</dt><dd class="text-xl font-bold">{{ d.activitiesTotal }}</dd></div>
          <div><dt class="text-muted">Completion rate</dt><dd class="text-xl font-bold">{{ d.completionRate !== undefined ? d.completionRate + '%' : 'n/a' }}</dd>
            <dd class="text-xs text-muted">completed of approved or later</dd></div>
          <div><dt class="text-muted">Approved reports</dt><dd class="text-xl font-bold">{{ d.reportsByStatus['APPROVED'] ?? 0 }}</dd></div>
          <div><dt class="text-muted">Objective progress</dt><dd class="text-xl font-bold">{{ d.objectiveProgress !== undefined ? d.objectiveProgress + '%' : 'n/a' }}</dd></div>
        </dl>
        @if (statuses(d).length) {
          <p class="mt-3 text-xs text-muted">@for (s of statuses(d); track s[0]) { <span class="mr-3">{{ s[0].replaceAll('_', ' ').toLowerCase() }}: <strong>{{ s[1] }}</strong></span> }</p>
        }
        <div class="mt-4 grid gap-4 text-sm md:grid-cols-2">
          <div><h4 class="font-medium">Objectives</h4>
            <ul class="mt-1 space-y-1">
              @for (o of d.objectives; track o.id) { <li class="flex justify-between gap-2"><a [routerLink]="['/objectives', o.id]" class="text-brand hover:underline dark:text-white">{{ o.title }}</a>
                <span class="text-muted">{{ o.progressPercent !== undefined ? o.progressPercent + '%' : '–' }}</span></li> }
              @empty { <li class="text-muted">No objectives yet.</li> }
            </ul></div>
          <div><h4 class="font-medium">Recently completed</h4>
            <ul class="mt-1 space-y-1">
              @for (a of d.recentlyCompleted; track a.id) { <li class="flex justify-between gap-2"><a [routerLink]="['/activities', a.id]" class="text-brand hover:underline dark:text-white">{{ a.title }}</a>
                <span class="text-muted">{{ a.completedAt | date: 'mediumDate' }}</span></li> }
              @empty { <li class="text-muted">Nothing completed yet.</li> }
            </ul></div>
        </div>
      }
    </div>`,
})
export class MinistryPerformance {
  readonly ministryId = input.required<string>();
  private readonly http = inject(HttpClient);
  protected readonly p = signal<Performance | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);

  constructor() {
    effect(() => {
      this.loading.set(true);
      this.error.set(null);
      this.http.get<ApiResponse<Performance>>(`/api/v1/ministries/${this.ministryId()}/performance`).pipe(map(r => r.data)).subscribe({
        next: d => { this.p.set(d); this.loading.set(false); }, error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
      });
    });
  }

  protected statuses(d: Performance): [string, number][] { return Object.entries(d.activitiesByStatus); }
}
