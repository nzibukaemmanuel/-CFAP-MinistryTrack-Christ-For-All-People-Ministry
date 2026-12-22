import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { PageResponse } from '../../core/models/api.models';
import { errorMessage } from '../../shared/util/errors';
import { AppNotification, NotificationsApi, notificationLink, NotificationPreferences } from './notifications.api';

@Component({
  selector: 'app-notifications-page',
  imports: [ReactiveFormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-3xl space-y-4">
      <div class="flex flex-wrap items-end justify-between gap-3">
        <div><h2 class="text-2xl font-bold">Notifications</h2><p class="text-sm text-muted">Approvals, reviews and decisions that need your attention.</p></div>
        <div class="flex items-center gap-3">
          <label class="flex items-center gap-2 text-sm"><input type="checkbox" [formControl]="unreadOnly" /> Unread only</label>
          <button type="button" class="btn-ghost" [disabled]="api.unread() === 0" (click)="readAll()">Mark all as read</button>
        </div>
      </div>
      @if (prefs(); as pr) {
        <div class="card flex flex-wrap items-center justify-between gap-2 p-4 text-sm">
          <label class="flex items-center gap-2">
            <input type="checkbox" [checked]="pr.emailEnabled" [disabled]="!pr.emailAvailable" (change)="toggleEmail($event)" />
            Email me when I have a new notification
          </label>
          @if (!pr.emailAvailable) { <span class="text-muted">Email delivery is not set up for this church yet.</span> }
          @else { <span class="text-muted">Emails contain only the title and a link; details stay behind your sign-in.</span> }
        </div>
      }
      <div class="card">
        @if (loading()) { <div class="skeleton m-4 h-20"></div> }
        @else if (error()) { <p role="alert" class="p-4 text-danger">{{ error() }} <button type="button" class="ml-2 underline" (click)="load()">Retry</button></p> }
        @else {
          <ul class="divide-y divide-line">
            @for (n of page()?.items; track n.id) {
              <li>
                <button type="button" class="flex w-full items-start gap-3 p-4 text-left hover:bg-brand/5" (click)="open(n)">
                  <span class="mt-1.5 h-2 w-2 shrink-0 rounded-full" [class.bg-brand]="!n.read" [class.bg-transparent]="n.read" aria-hidden="true"></span>
                  <span class="min-w-0 flex-1">
                    <span class="block text-sm" [class.font-semibold]="!n.read">{{ n.title }}@if (!n.read) { <span class="sr-only"> (unread)</span> }</span>
                    @if (n.message) { <span class="block text-sm text-muted">{{ n.message }}</span> }
                    <span class="block text-xs text-muted">{{ n.createdAt | date: 'medium' }}</span>
                  </span>
                </button>
              </li>
            } @empty { <li class="p-8 text-center text-muted">You have no notifications.</li> }
          </ul>
        }
      </div>
      @if (page(); as p) {
        <nav class="flex items-center justify-between text-sm" aria-label="Pagination">
          <span class="text-muted">{{ p.totalItems }} notification{{ p.totalItems === 1 ? '' : 's' }}</span>
          <div class="flex items-center gap-2">
            <button type="button" class="btn-ghost" [disabled]="p.page === 0" (click)="go(p.page - 1)">Previous</button>
            <span>Page {{ p.page + 1 }} of {{ p.totalPages || 1 }}</span>
            <button type="button" class="btn-ghost" [disabled]="p.page + 1 >= p.totalPages" (click)="go(p.page + 1)">Next</button>
          </div>
        </nav>
      }
    </section>`,
})
export class NotificationsPage {
  protected readonly api = inject(NotificationsApi);
  private readonly router = inject(Router);
  protected readonly unreadOnly = new FormControl(false, { nonNullable: true });
  protected readonly page = signal<PageResponse<AppNotification> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly prefs = signal<NotificationPreferences | null>(null);
  private pageNo = 0;

  constructor() {
    this.unreadOnly.valueChanges.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(() => { this.pageNo = 0; this.load(); });
    this.load();
    this.api.preferences().subscribe({ next: x => this.prefs.set(x), error: () => undefined });
  }

  protected toggleEmail(ev: Event): void {
    const on = (ev.target as HTMLInputElement).checked;
    this.api.setEmail(on).subscribe({ next: x => this.prefs.set(x), error: e => { this.error.set(errorMessage(e)); this.prefs.update(x => x && { ...x }); } });
  }

  protected go(p: number): void { this.pageNo = p; this.load(); }

  protected load(): void {
    this.loading.set(true);
    this.api.list(this.pageNo, 20, this.unreadOnly.value).subscribe({
      next: p => { this.page.set(p); this.error.set(null); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }

  protected open(n: AppNotification): void {
    if (!n.read) this.api.markRead(n.id).subscribe({ next: () => this.load(), error: () => undefined });
    const link = notificationLink(n);
    if (link) void this.router.navigate(link);
  }

  protected readAll(): void { this.api.markAllRead().subscribe({ next: () => this.load(), error: e => this.error.set(errorMessage(e)) }); }
}
