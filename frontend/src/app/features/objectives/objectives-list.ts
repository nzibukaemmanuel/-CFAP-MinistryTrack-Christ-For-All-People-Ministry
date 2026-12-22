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
import { OBJECTIVE_STATUS_CLASS, ObjectiveDetail, ObjectiveSummary, ObjectivesApi } from './objectives.api';
import { ObjectiveFormDialog } from './objective-dialogs';
import { ExportMenu } from '../exports/export-menu';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { PAGE_SIZE, Pager } from '../../shared/components/pager';

@Component({
  selector: 'app-objectives-list',
  imports: [ReactiveFormsModule, RouterLink, DatePipe, ExportMenu, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div><h2 class="text-2xl font-bold">Objectives</h2><p class="text-sm text-muted">Church-wide and department objectives with measurable indicators.</p></div>
        <div class="flex items-center gap-2"><app-export-menu dataset="objectives" label="objectives" />@if (canCreate) { <button type="button" class="btn-primary" (click)="create()">New objective</button> }</div>
      </div>
      <div class="card flex flex-wrap items-end gap-3 p-3">
        <div class="field min-w-52 flex-1"><label for="q">Search</label><input id="q" type="search" class="input" [formControl]="search" placeholder="Objective title" /></div>
        <div class="field"><label for="sc">Scope</label><select id="sc" class="input" [formControl]="scope"><option value="">All</option><option value="CHURCH">Church</option><option value="MINISTRY">Department</option></select></div>
        <div class="field"><label for="st">Status</label><select id="st" class="input" [formControl]="status"><option value="">All</option><option value="DRAFT">Draft</option><option value="ACTIVE">Active</option><option value="ACHIEVED">Achieved</option><option value="CLOSED">Closed</option></select></div>
      </div>
      <div class="card overflow-x-auto">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Objectives</caption>
          <thead class="border-b border-line text-xs uppercase text-muted"><tr>
            <th scope="col" class="p-3">Objective</th><th scope="col" class="p-3">Owner</th><th scope="col" class="p-3">Period</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3">Progress</th><th scope="col" class="p-3 text-right"><span class="sr-only">Actions</span></th></tr></thead>
          <tbody>
            @if (loading()) { @for (i of [1,2,3]; track i) { <tr><td colspan="6" class="p-3"><div class="skeleton h-6"></div></td></tr> } }
            @else if (error()) { <tr><td colspan="6" class="p-8 text-center text-danger" role="alert">{{ error() }} <button type="button" class="ml-2 underline" (click)="load()">Retry</button></td></tr> }
            @else if (page()?.items?.length === 0) { <tr><td colspan="6" class="p-10 text-center text-muted">No objectives found.</td></tr> }
            @else {
              @for (o of page()?.items; track o.id) {
                <tr class="border-b border-line last:border-0 hover:bg-brand/5">
                  <td class="p-3"><a [routerLink]="['/objectives', o.id]" class="font-medium text-brand hover:underline dark:text-white">{{ o.title }}</a>
                    @if (o.parent) { <div class="text-xs text-muted">Supports: {{ o.parent.title }}</div> }</td>
                  <td class="p-3">{{ o.scope === 'CHURCH' ? 'Church-wide' : o.ministryName }}</td>
                  <td class="p-3 whitespace-nowrap">{{ o.startDate | date: 'mediumDate' }} – {{ o.endDate | date: 'mediumDate' }}</td>
                  <td class="p-3"><span class="badge" [class]="cls[o.status]">{{ o.status.toLowerCase() }}</span></td>
                  <td class="p-3">
                    @if (o.progressPercent !== undefined) {
                      <div class="h-2 w-24 overflow-hidden rounded bg-line" role="progressbar" [attr.aria-valuenow]="o.progressPercent" aria-valuemin="0" aria-valuemax="100" [attr.aria-label]="'Progress of ' + o.title"><div class="h-full bg-brand" [style.width.%]="o.progressPercent"></div></div>
                      <span class="text-xs text-muted">{{ o.progressPercent }}%</span>
                    } @else { <span class="text-xs text-muted">{{ o.indicatorCount ? 'No measurements yet' : 'No indicators' }}</span> }
                  </td>
                                  <td class="p-3 text-right"><app-row-actions [items]="actions(o)" label="Actions for this objective" /></td>
                </tr>
              }
            }
          </tbody>
        </table>
      </div>
      @if (page(); as p) { <app-pager [page]="p.page" [total]="p.totalItems" noun="objective" (pageChange)="go($event)" /> }
    </section>`,
})
export class ObjectivesList {
  protected actions(o: { id: string }): RowAction[] {
    return [{ label: 'Open', run: () => void this.router.navigate(['/objectives', o.id]) }];
  }
  private readonly api = inject(ObjectivesApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly auth = inject(AuthService);
  protected readonly canCreate = this.auth.hasPermission('OBJECTIVE_CHURCH_MANAGE') || this.auth.hasPermission('OBJECTIVE_MINISTRY_MANAGE');
  protected readonly cls = OBJECTIVE_STATUS_CLASS;
  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly scope = new FormControl('', { nonNullable: true });
  protected readonly status = new FormControl('', { nonNullable: true });
  protected readonly page = signal<PageResponse<ObjectiveSummary> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  private ministries: Ministry[] = [];
  private churchObjectives: ObjectiveSummary[] = [];
  private pageIndex = 0;

  constructor() {
    const d = inject(DestroyRef);
    inject(MinistriesApi).list({ status: 'ACTIVE', page: 0, size: 100 }).subscribe({ next: p => (this.ministries = p.items), error: () => (this.ministries = []) });
    this.api.list({ scope: 'CHURCH', page: 0, size: 100 }).subscribe({ next: p => (this.churchObjectives = p.items), error: () => (this.churchObjectives = []) });
    this.search.valueChanges.pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(d)).subscribe(() => this.reset());
    merge(this.scope.valueChanges, this.status.valueChanges).pipe(takeUntilDestroyed(d)).subscribe(() => this.reset());
    this.load();
  }

  private reset(): void { this.pageIndex = 0; this.load(); }
  protected go(p: number): void { this.pageIndex = p; this.load(); }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.list({ q: this.search.value.trim(), scope: this.scope.value, status: this.status.value, page: this.pageIndex, size: PAGE_SIZE }).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }

  protected create(): void {
    const data = { ministries: this.ministries.filter(m => m.canManageMembers && this.auth.hasPermission('OBJECTIVE_MINISTRY_MANAGE')), churchObjectives: this.churchObjectives,
      canChurch: this.auth.hasPermission('OBJECTIVE_CHURCH_MANAGE'), canMinistry: this.auth.hasPermission('OBJECTIVE_MINISTRY_MANAGE') };
    this.dialog.open(ObjectiveFormDialog, { data, width: '640px', autoFocus: 'first-tabbable' }).afterClosed().subscribe((d: ObjectiveDetail | undefined) => {
      if (d) { this.toast.success('Objective created.'); void this.router.navigate(['/objectives', d.summary.id]); }
    });
  }
}
