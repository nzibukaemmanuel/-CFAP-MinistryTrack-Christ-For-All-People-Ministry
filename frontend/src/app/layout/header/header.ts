import { ChangeDetectionStrategy, Component, DestroyRef, inject, output } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { timer } from 'rxjs';
import { LiveNotifications } from '../../features/notifications/live-notifications';
import { NotificationsApi } from '../../features/notifications/notifications.api';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { BrandingService } from '../../core/services/branding.service';
import { LanguageSwitcher } from '../../core/i18n/language-switcher';
import { ThemeService } from '../../core/services/theme.service';

@Component({
  selector: 'app-header',
  imports: [RouterLink, LanguageSwitcher],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header class="flex h-16 items-center gap-3 border-b border-line bg-surface px-4">
      <button type="button" (click)="menuToggle.emit()" aria-label="Toggle navigation menu"
              class="rounded-lg p-2 text-muted hover:bg-brand/5 hover:text-ink">
        <svg class="h-6 w-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" aria-hidden="true">
          <path d="M4 6h16M4 12h16M4 18h16"/></svg>
      </button>
      <div class="min-w-0 flex-1">
        <h1 class="truncate text-base font-semibold sm:text-lg">{{ branding.appName() }}</h1>
        <p class="hidden truncate text-xs text-muted sm:block">{{ branding.churchName() }}</p>
      </div>
      <app-language-switcher />
      <button type="button" (click)="theme.toggle()" [attr.aria-pressed]="theme.theme() === 'dark'"
              aria-label="Toggle dark theme" class="rounded-lg p-2 text-muted hover:bg-brand/5 hover:text-ink">
        @if (theme.theme() === 'dark') {
          <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" aria-hidden="true">
            <circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>
        } @else {
          <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M21 12.8A9 9 0 1111.2 3a7 7 0 009.8 9.8z"/></svg>
        }
      </button>
      @if (auth.user(); as u) {
        <a routerLink="/notifications" class="relative rounded-lg p-2 text-muted hover:bg-brand/5 hover:text-ink" aria-label="Notifications">
          <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 8a6 6 0 1112 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.9 1.9 0 003.4 0"/></svg>
          @if (notifications.unread() > 0) { <span class="absolute -right-0.5 -top-0.5 min-w-4 rounded-full bg-danger px-1 text-center text-[10px] font-bold leading-4 text-white">{{ notifications.unread() > 99 ? '99+' : notifications.unread() }}<span class="sr-only"> unread</span></span> }
        </a>
        <a routerLink="/profile" class="hidden max-w-48 truncate rounded-lg px-2 py-1 text-sm hover:bg-brand/5 sm:block" title="My profile">
          {{ auth.displayName() }}
        </a>
        <button type="button" class="btn-ghost" (click)="signOut()">Sign out</button>
      }
    </header>`,
})
export class Header {
  protected readonly branding = inject(BrandingService);
  protected readonly theme = inject(ThemeService);
  protected readonly auth = inject(AuthService);
  readonly menuToggle = output<void>();
  protected readonly notifications = inject(NotificationsApi);

  constructor() {
    const live = inject(LiveNotifications);
    live.start();
    inject(DestroyRef).onDestroy(() => live.stop());
    timer(0, 60000).pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(() => this.notifications.refreshCount());
  }

  protected signOut(): void { this.auth.logout().subscribe(); }
}
