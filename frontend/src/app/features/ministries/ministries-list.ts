import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatDialog } from '@angular/material/dialog';
import { Router, RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { PageResponse } from '../../core/models/api.models';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { Category, MinistriesApi, Ministry } from './ministries.api';
import { MinistryFormDialog } from './ministry-dialogs';

@Component({
  selector: 'app-ministries-list',
  imports: [ReactiveFormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 class="text-2xl font-bold">Departments</h2>
          <p class="text-sm text-muted">{{ canCreate ? 'All ministries of the church.' : 'The ministries you belong to.' }}</p>
        </div>
        @if (canCreate) { <button type="button" class="btn-primary" (click)="create()">New department</button> }
      </div>

      <div class="card flex flex-wrap items-end gap-3 p-3">
        <div class="field min-w-56 flex-1"><label for="q">Search</label><input id="q" type="search" class="input" [formControl]="search" placeholder="Department name" /></div>
        <div class="field"><label for="cat">Category</label>
          <select id="cat" class="input" [formControl]="category"><option value="">All</option>
            @for (c of categories(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }</select></div>
        <div class="field"><label for="st">Status</label>
          <select id="st" class="input" [formControl]="status"><option value="">All</option><option value="ACTIVE">Active</option><option value="INACTIVE">Inactive</option></select></div>
      </div>

      @if (loading()) {
        <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">@for (i of [1,2,3,4,5,6]; track i) { <div class="skeleton h-32"></div> }</div>
      } @else if (error()) {
        <div class="card p-6 text-center text-danger" role="alert">{{ error() }} <button type="button" class="ml-2 underline" (click)="load()">Retry</button></div>
      } @else if (page()?.items?.length === 0) {
        <div class="card p-10 text-center text-muted">No departments found.</div>
      } @else {
        <ul class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          @for (m of page()?.items; track m.id) {
            <li>
              <a [routerLink]="['/ministries', m.id]" class="card block h-full p-4 transition hover:border-brand">
                <div class="flex items-start justify-between gap-2">
                  <h3 class="font-semibold">{{ m.name }}</h3>
                  <span class="badge" [class]="m.status === 'ACTIVE' ? 'bg-success/15 text-success' : 'bg-muted/20 text-muted'">{{ m.status === 'ACTIVE' ? 'Active' : 'Inactive' }}</span>
                </div>
                @if (m.categoryName) { <p class="mt-1 text-xs text-muted">{{ m.categoryName }}</p> }
                <p class="mt-2 line-clamp-2 text-sm text-muted">{{ m.description || 'No description yet.' }}</p>
                <dl class="mt-3 flex justify-between text-xs">
                  <div><dt class="text-muted">Leader</dt><dd class="font-medium">{{ m.leader?.name ?? 'Unassigned' }}</dd></div>
                  <div class="text-right"><dt class="text-muted">Members</dt><dd class="font-medium">{{ m.memberCount }}</dd></div>
                </dl>
              </a>
            </li>
          }
        </ul>
      }

      @if (page(); as p) {
        <nav class="flex items-center justify-between text-sm" aria-label="Pagination">
          <span class="text-muted">{{ p.totalItems }} ministr{{ p.totalItems === 1 ? 'y' : 'ies' }}</span>
          <div class="flex items-center gap-2">
            <button type="button" class="btn-ghost" [disabled]="p.page === 0" (click)="go(p.page - 1)">Previous</button>
            <span>Page {{ p.page + 1 }} of {{ p.totalPages || 1 }}</span>
            <button type="button" class="btn-ghost" [disabled]="p.page + 1 >= p.totalPages" (click)="go(p.page + 1)">Next</button>
          </div>
        </nav>
      }
    </section>`,
})
export class MinistriesList {
  private readonly api = inject(MinistriesApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  protected readonly canCreate = inject(AuthService).hasPermission('MINISTRY_MANAGE');
  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly category = new FormControl('', { nonNullable: true });
  protected readonly status = new FormControl('', { nonNullable: true });
  protected readonly categories = signal<Category[]>([]);
  protected readonly page = signal<PageResponse<Ministry> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  private pageIndex = 0;

  constructor() {
    const d = inject(DestroyRef);
    this.api.categories().subscribe({ next: c => this.categories.set(c), error: () => this.categories.set([]) });
    this.search.valueChanges.pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(d)).subscribe(() => this.reset());
    for (const c of [this.category, this.status]) c.valueChanges.pipe(takeUntilDestroyed(d)).subscribe(() => this.reset());
    this.load();
  }

  private reset(): void { this.pageIndex = 0; this.load(); }
  protected go(p: number): void { this.pageIndex = p; this.load(); }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.list({ q: this.search.value.trim(), status: this.status.value, categoryId: this.category.value, page: this.pageIndex, size: 12 }).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }

  protected create(): void {
    this.dialog.open(MinistryFormDialog, { data: { categories: this.categories(), canPickLeader: true }, width: '560px', autoFocus: 'first-tabbable' })
      .afterClosed().subscribe((m: Ministry | undefined) => {
        if (m) { this.toast.success(`${m.name} created.`); void this.router.navigate(['/ministries', m.id]); }
      });
  }
}
