import { ChangeDetectionStrategy, Component, inject, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { BrandingService } from '../../core/services/branding.service';
import { ThemeService } from '../../core/services/theme.service';

@Component({
  selector: 'app-header',
  imports: [RouterLink],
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

  protected signOut(): void { this.auth.logout().subscribe(); }
}
