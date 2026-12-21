import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatDialog } from '@angular/material/dialog';
import { debounceTime, distinctUntilChanged } from 'rxjs';
import { Role, User } from '../../core/auth/auth.models';
import { AuthService } from '../../core/auth/auth.service';
import { ConfirmService } from '../../core/services/confirm.service';
import { ToastService } from '../../core/services/toast.service';
import { PageResponse } from '../../core/models/api.models';
import { errorMessage } from '../../shared/util/errors';
import { TempPasswordDialog, UserFormDialog } from './user-dialogs';
import { UsersApi } from './users.api';

@Component({
  selector: 'app-users-list',
  imports: [ReactiveFormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 class="text-2xl font-bold">Users</h2>
          <p class="text-sm text-muted">Manage accounts, roles and access.</p>
        </div>
        <button type="button" class="btn-primary" (click)="create()">New user</button>
      </div>

      <div class="card flex flex-wrap items-end gap-3 p-3">
        <div class="field min-w-56 flex-1">
          <label for="search">Search</label>
          <input id="search" type="search" class="input" [formControl]="search" placeholder="Name or email" />
        </div>
        <div class="field">
          <label for="role">Role</label>
          <select id="role" class="input" [formControl]="role">
            <option value="">All roles</option>
            @for (r of roles(); track r.code) { <option [value]="r.code">{{ r.name }}</option> }
          </select>
        </div>
        <div class="field">
          <label for="status">Status</label>
          <select id="status" class="input" [formControl]="status">
            <option value="">All</option><option value="true">Active</option><option value="false">Deactivated</option>
          </select>
        </div>
      </div>

      <div class="card overflow-x-auto">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">User accounts</caption>
          <thead class="border-b border-line text-xs uppercase text-muted">
            <tr><th scope="col" class="p-3">Name</th><th scope="col" class="p-3">Roles</th><th scope="col" class="p-3">Status</th>
                <th scope="col" class="p-3">Last sign-in</th><th scope="col" class="p-3 text-right">Actions</th></tr>
          </thead>
          <tbody>
            @if (loading()) {
              @for (i of skeleton; track i) { <tr><td colspan="5" class="p-3"><div class="skeleton h-6 w-full"></div></td></tr> }
            } @else if (error()) {
              <tr><td colspan="5" class="p-6 text-center text-danger" role="alert">{{ error() }}
                <button type="button" class="ml-2 underline" (click)="load()">Retry</button></td></tr>
            } @else if (page()?.items?.length === 0) {
              <tr><td colspan="5" class="p-8 text-center text-muted">No users match your filters.</td></tr>
            } @else {
              @for (u of page()?.items; track u.id) {
                <tr class="border-b border-line last:border-0">
                  <td class="p-3"><div class="font-medium">{{ u.firstName }} {{ u.lastName }}</div><div class="text-xs text-muted">{{ u.email }}</div></td>
                  <td class="p-3">
                    @for (r of u.roles; track r) { <span class="badge mr-1 bg-brand/10 text-brand dark:text-white">{{ roleName(r) }}</span> }
                  </td>
                  <td class="p-3">
                    @if (u.enabled) { <span class="badge bg-success/15 text-success">Active</span> }
                    @else { <span class="badge bg-danger/15 text-danger">Deactivated</span> }
                  </td>
                  <td class="p-3 text-muted">{{ u.lastLoginAt ? (u.lastLoginAt | date: 'medium') : 'Never' }}</td>
                  <td class="p-3 text-right whitespace-nowrap">
                    <button type="button" class="btn-ghost" (click)="edit(u)" [attr.aria-label]="'Edit ' + u.email">Edit</button>
                    @if (u.id !== me()?.id) {
                      <button type="button" class="btn-ghost ml-1" (click)="toggle(u)"
                              [attr.aria-label]="(u.enabled ? 'Deactivate ' : 'Activate ') + u.email">{{ u.enabled ? 'Deactivate' : 'Activate' }}</button>
                    }
                  </td>
                </tr>
              }
            }
          </tbody>
        </table>
      </div>

      @if (page(); as p) {
        <nav class="flex items-center justify-between text-sm" aria-label="Pagination">
          <span class="text-muted">{{ p.totalItems }} user{{ p.totalItems === 1 ? '' : 's' }}</span>
          <div class="flex items-center gap-2">
            <button type="button" class="btn-ghost" [disabled]="p.page === 0" (click)="go(p.page - 1)">Previous</button>
            <span>Page {{ p.page + 1 }} of {{ p.totalPages || 1 }}</span>
            <button type="button" class="btn-ghost" [disabled]="p.page + 1 >= p.totalPages" (click)="go(p.page + 1)">Next</button>
          </div>
        </nav>
      }
    </section>`,
})
export class UsersList {
  private readonly api = inject(UsersApi);
  private readonly dialog = inject(MatDialog);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly me = inject(AuthService).user;

  protected readonly skeleton = [1, 2, 3, 4, 5];
  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly role = new FormControl('', { nonNullable: true });
  protected readonly status = new FormControl('', { nonNullable: true });
  protected readonly roles = signal<Role[]>([]);
  protected readonly page = signal<PageResponse<User> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  private pageIndex = 0;

  constructor() {
    this.api.roles().subscribe({ next: r => this.roles.set(r), error: () => this.roles.set([]) });
    this.search.valueChanges.pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(this.destroyRef))
      .subscribe(() => { this.pageIndex = 0; this.load(); });
    for (const c of [this.role, this.status]) {
      c.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => { this.pageIndex = 0; this.load(); });
    }
    this.load();
  }

  protected roleName(code: string): string { return this.roles().find(r => r.code === code)?.name ?? code; }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    const s = this.status.value;
    this.api.list({ q: this.search.value.trim(), role: this.role.value, enabled: s === '' ? null : s === 'true',
                    page: this.pageIndex, size: 15 }).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }

  protected go(p: number): void { this.pageIndex = p; this.load(); }

  protected create(): void {
    this.dialog.open(UserFormDialog, { data: { roles: this.roles() }, width: '560px', autoFocus: 'first-tabbable' })
      .afterClosed().subscribe((r: { created: User; temporaryPassword: string } | undefined) => {
        if (!r) return;
        this.load();
        this.dialog.open(TempPasswordDialog, { data: { email: r.created.email, password: r.temporaryPassword }, width: '480px', disableClose: true });
      });
  }

  protected edit(u: User): void {
    this.dialog.open(UserFormDialog, { data: { roles: this.roles(), user: u }, width: '560px', autoFocus: 'first-tabbable' })
      .afterClosed().subscribe(saved => { if (saved) { this.toast.success('User updated.'); this.load(); } });
  }

  protected toggle(u: User): void {
    const next = !u.enabled;
    this.confirm.ask({
      title: next ? 'Activate user?' : 'Deactivate user?',
      message: next ? `${u.email} will be able to sign in again.`
                    : `${u.email} will be signed out and unable to sign in. Their history is kept.`,
      confirmLabel: next ? 'Activate' : 'Deactivate', danger: !next,
    }).subscribe(ok => {
      if (!ok) return;
      this.api.setEnabled(u.id, next).subscribe({
        next: () => { this.toast.success(next ? 'User activated.' : 'User deactivated.'); this.load(); },
        error: e => this.toast.error(errorMessage(e)),
      });
    });
  }
}
