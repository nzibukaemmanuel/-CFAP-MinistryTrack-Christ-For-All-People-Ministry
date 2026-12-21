import { DatePipe } from '@angular/common';
import { HttpClient, HttpParams } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, distinctUntilChanged, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';
import { errorMessage } from '../../shared/util/errors';

interface AuditEntry {
  id: string; actorEmail: string | null; action: string; entityType: string; entityId: string | null;
  details: string | null; ipAddress: string | null; occurredAt: string;
}

@Component({
  selector: 'app-audit-logs',
  imports: [ReactiveFormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-4">
      <div><h2 class="text-2xl font-bold">Audit log</h2><p class="text-sm text-muted">Who did what, and when. Entries cannot be edited or deleted.</p></div>
      <div class="card flex flex-wrap gap-3 p-3">
        <div class="field min-w-56 flex-1"><label for="actor">Actor email</label><input id="actor" class="input" [formControl]="actor" /></div>
        <div class="field"><label for="action">Action</label>
          <select id="action" class="input" [formControl]="action">
            <option value="">All actions</option>
            @for (a of actions; track a) { <option [value]="a">{{ a }}</option> }
          </select></div>
      </div>
      <div class="card overflow-x-auto">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Audit log entries</caption>
          <thead class="border-b border-line text-xs uppercase text-muted">
            <tr><th scope="col" class="p-3">When</th><th scope="col" class="p-3">Actor</th><th scope="col" class="p-3">Action</th>
                <th scope="col" class="p-3">Entity</th><th scope="col" class="p-3">Details</th></tr></thead>
          <tbody>
            @if (loading()) { @for (i of [1,2,3,4,5]; track i) { <tr><td colspan="5" class="p-3"><div class="skeleton h-6"></div></td></tr> } }
            @else if (error()) { <tr><td colspan="5" class="p-6 text-center text-danger" role="alert">{{ error() }}</td></tr> }
            @else if (page()?.items?.length === 0) { <tr><td colspan="5" class="p-8 text-center text-muted">No audit entries found.</td></tr> }
            @else { @for (e of page()?.items; track e.id) {
              <tr class="border-b border-line align-top last:border-0">
                <td class="p-3 whitespace-nowrap">{{ e.occurredAt | date: 'medium' }}</td>
                <td class="p-3">{{ e.actorEmail ?? 'system' }}</td>
                <td class="p-3"><span class="badge bg-brand/10 text-brand dark:text-white">{{ e.action }}</span></td>
                <td class="p-3">{{ e.entityType }}<div class="text-xs text-muted break-all">{{ e.entityId }}</div></td>
                <td class="p-3 text-muted break-words">{{ e.details }}</td>
              </tr> } }
          </tbody>
        </table>
      </div>
      @if (page(); as p) {
        <nav class="flex items-center justify-between text-sm" aria-label="Pagination">
          <span class="text-muted">{{ p.totalItems }} entries</span>
          <div class="flex items-center gap-2">
            <button type="button" class="btn-ghost" [disabled]="p.page === 0" (click)="go(p.page - 1)">Previous</button>
            <span>Page {{ p.page + 1 }} of {{ p.totalPages || 1 }}</span>
            <button type="button" class="btn-ghost" [disabled]="p.page + 1 >= p.totalPages" (click)="go(p.page + 1)">Next</button>
          </div>
        </nav>
      }
    </section>`,
})
export class AuditLogs {
  private readonly http = inject(HttpClient);
  protected readonly actions = ['USER_CREATED', 'USER_UPDATED', 'USER_STATUS_CHANGED', 'USER_ROLES_CHANGED', 'PASSWORD_CHANGED',
    'PASSWORD_RESET_REQUESTED', 'PASSWORD_RESET', 'ACCOUNT_LOCKED', 'REFRESH_TOKEN_REUSE_DETECTED'];
  protected readonly actor = new FormControl('', { nonNullable: true });
  protected readonly action = new FormControl('', { nonNullable: true });
  protected readonly page = signal<PageResponse<AuditEntry> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  private pageIndex = 0;

  constructor() {
    const destroy = inject(DestroyRef);
    this.actor.valueChanges.pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(destroy)).subscribe(() => this.reset());
    this.action.valueChanges.pipe(takeUntilDestroyed(destroy)).subscribe(() => this.reset());
    this.load();
  }

  private reset(): void { this.pageIndex = 0; this.load(); }
  protected go(p: number): void { this.pageIndex = p; this.load(); }

  private load(): void {
    this.loading.set(true);
    this.error.set(null);
    let params = new HttpParams().set('page', this.pageIndex).set('size', 20);
    if (this.actor.value.trim()) params = params.set('actor', this.actor.value.trim());
    if (this.action.value) params = params.set('action', this.action.value);
    this.http.get<ApiResponse<PageResponse<AuditEntry>>>('/api/v1/audit-logs', { params }).pipe(map(r => r.data)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }
}
