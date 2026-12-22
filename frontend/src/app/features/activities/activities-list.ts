import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatDialog } from '@angular/material/dialog';
import { Router, RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, merge } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { PageResponse } from '../../core/models/api.models';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { MinistriesApi, Ministry } from '../ministries/ministries.api';
import { ActivitiesApi, ActivityCategory, ActivityDetail, ActivitySummary, STATUS_CLASS, STATUS_LABEL } from './activities.api';
import { ActivityFormDialog } from './activity-dialogs';
import { ExportMenu } from '../exports/export-menu';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { PAGE_SIZE, Pager } from '../../shared/components/pager';

@Component({
  selector: 'app-activities-list',
  imports: [ReactiveFormsModule, RouterLink, DatePipe, ExportMenu, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 class="text-2xl font-bold">Activities</h2>
          <p class="text-sm text-muted">Plans, approvals and execution across departments.</p>
        </div>
        <div class="flex items-center gap-2">
          <app-export-menu dataset="activities" label="activities" />
          <a routerLink="/calendar" class="btn-ghost">Calendar</a>
          @if (canPlan) { <button type="button" class="btn-primary" (click)="create()">Plan activity</button> }
        </div>
      </div>

      <div class="card flex flex-wrap items-end gap-3 p-3">
        <div class="field min-w-52 flex-1"><label for="q">Search</label><input id="q" type="search" class="input" [formControl]="search" placeholder="Activity title" /></div>
        <div class="field"><label for="min">Department</label>
          <select id="min" class="input" [formControl]="ministry"><option value="">All</option>@for (m of ministries(); track m.id) { <option [value]="m.id">{{ m.name }}</option> }</select></div>
        <div class="field"><label for="st">Status</label>
          <select id="st" class="input" [formControl]="status"><option value="">All</option>
            @for (s of statuses; track s[0]) { <option [value]="s[0]">{{ s[1] }}</option> }</select></div>
        <label class="flex items-center gap-2 pb-2 text-sm"><input type="checkbox" [formControl]="mine" /> Assigned to me</label>
        @if (canApprove) { <button type="button" class="btn-ghost" (click)="status.setValue('SUBMITTED')">Awaiting my approval</button> }
      </div>

      <div class="card overflow-x-auto">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Activities</caption>
          <thead class="border-b border-line text-xs uppercase text-muted">
            <tr><th scope="col" class="p-3">Activity</th><th scope="col" class="p-3">Department</th><th scope="col" class="p-3">When</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3">Progress</th><th scope="col" class="p-3 text-right"><span class="sr-only">Actions</span></th></tr>
          </thead>
          <tbody>
            @if (loading()) {
              @for (i of [1,2,3,4]; track i) { <tr><td colspan="6" class="p-3"><div class="skeleton h-6"></div></td></tr> }
            } @else if (error()) {
              <tr><td colspan="6" class="p-8 text-center text-danger" role="alert">{{ error() }} <button type="button" class="ml-2 underline" (click)="load()">Retry</button></td></tr>
            } @else if (page()?.items?.length === 0) {
              <tr><td colspan="6" class="p-10 text-center text-muted">No activities match these filters.</td></tr>
            } @else {
              @for (a of page()?.items; track a.id) {
                <tr class="border-b border-line last:border-0 hover:bg-brand/5">
                  <td class="p-3"><a [routerLink]="['/activities', a.id]" class="font-medium text-brand underline-offset-2 hover:underline dark:text-white">{{ a.title }}</a>
                    <div class="text-xs text-muted">{{ a.categoryName }}@if (a.location) { · {{ a.location }} }</div></td>
                  <td class="p-3">{{ a.ministryName }}</td>
                  <td class="p-3 whitespace-nowrap">{{ a.startAt | date: 'medium' }}</td>
                  <td class="p-3"><span class="badge" [class]="cls[a.status]">{{ label[a.status] }}</span></td>
                  <td class="p-3">
                    <div class="h-2 w-24 overflow-hidden rounded bg-line" role="progressbar" [attr.aria-valuenow]="a.progressPercent" aria-valuemin="0" aria-valuemax="100" [attr.aria-label]="'Progress of ' + a.title">
                      <div class="h-full bg-brand" [style.width.%]="a.progressPercent"></div></div>
                    <span class="text-xs text-muted">{{ a.progressPercent }}%</span>
                  </td>
                                  <td class="p-3 text-right"><app-row-actions [items]="actions(a)" label="Actions for this activity" /></td>
                </tr>
              }
            }
          </tbody>
        </table>
      </div>

      @if (page(); as p) { <app-pager [page]="p.page" [total]="p.totalItems" noun="activity" (pageChange)="go($event)" /> }
    </section>`,
})
export class ActivitiesList {
  protected actions(a: { id: string }): RowAction[] {
    return [{ label: 'Open', run: () => void this.router.navigate(['/activities', a.id]) }];
  }
  private readonly api = inject(ActivitiesApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly auth = inject(AuthService);
  protected readonly canPlan = this.auth.hasPermission('ACTIVITY_PLAN');
  protected readonly canApprove = this.auth.hasPermission('ACTIVITY_APPROVE');
  protected readonly label = STATUS_LABEL;
  protected readonly cls = STATUS_CLASS;
  protected readonly statuses = Object.entries(STATUS_LABEL);
  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly ministry = new FormControl('', { nonNullable: true });
  protected readonly status = new FormControl('', { nonNullable: true });
  protected readonly mine = new FormControl(false, { nonNullable: true });
  protected readonly ministries = signal<Ministry[]>([]);
  protected readonly categories = signal<ActivityCategory[]>([]);
  protected readonly page = signal<PageResponse<ActivitySummary> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  private pageIndex = 0;

  constructor() {
    const d = inject(DestroyRef);
    inject(MinistriesApi).list({ status: 'ACTIVE', page: 0, size: 100 }).subscribe({ next: p => this.ministries.set(p.items), error: () => this.ministries.set([]) });
    this.api.categories().subscribe({ next: c => this.categories.set(c), error: () => this.categories.set([]) });
    this.search.valueChanges.pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(d)).subscribe(() => this.reset());
    merge(this.ministry.valueChanges, this.status.valueChanges, this.mine.valueChanges).pipe(takeUntilDestroyed(d)).subscribe(() => this.reset());
    this.load();
  }

  private reset(): void { this.pageIndex = 0; this.load(); }
  protected go(p: number): void { this.pageIndex = p; this.load(); }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.list({ q: this.search.value.trim(), ministryId: this.ministry.value, status: this.status.value, mine: this.mine.value, page: this.pageIndex, size: PAGE_SIZE }).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }

  protected create(): void {
    // Only ministries the user leads are valid targets; the server enforces this too.
    this.dialog.open(ActivityFormDialog, { data: { ministries: this.ministries().filter(m => m.canManageMembers), categories: this.categories() }, width: '720px', autoFocus: 'first-tabbable' })
      .afterClosed().subscribe((d: ActivityDetail | undefined) => {
        if (d) { this.toast.success('Draft saved.'); void this.router.navigate(['/activities', d.summary.id]); }
      });
  }
}
