import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageSwitcher } from '../../core/i18n/language-switcher';
import { BrandingService } from '../../core/services/branding.service';
import { ThemeService } from '../../core/services/theme.service';
import { Logo } from '../../shared/components/logo/logo';

/** The public members portal: no sign-in, with a link into the staff system. */
@Component({
  selector: 'app-portal-layout',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Logo, LanguageSwitcher],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a href="#portal-main" class="sr-only focus:not-sr-only focus:absolute focus:left-2 focus:top-2 focus:rounded focus:bg-surface focus:p-2">Skip to content</a>
    <header class="border-b border-line bg-surface">
      <div class="mx-auto flex max-w-6xl flex-wrap items-center gap-x-6 gap-y-2 px-4 py-3">
        <a routerLink="/" class="flex items-center gap-3" aria-label="Home">
          <app-logo [size]="44" />
          <span class="leading-tight"><span class="block text-base font-bold">{{ branding.churchName() }}</span><span class="block text-xs text-muted">Members portal</span></span>
        </a>
        <div class="ml-auto flex items-center gap-2">
          <app-language-switcher />
          <button type="button" (click)="theme.toggle()" [attr.aria-pressed]="theme.theme() === 'dark'" aria-label="Toggle dark theme" class="rounded-lg p-2 text-muted hover:bg-brand/5 hover:text-ink">
            <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 12.8A9 9 0 1111.2 3a7 7 0 009.8 9.8z"/></svg>
          </button>
          @if (auth.isAuthenticated()) { <a routerLink="/overview" class="btn-primary">Staff area</a> }
          @else { <a routerLink="/register" class="btn-ghost">Create an account</a><a routerLink="/login" class="btn-primary">Staff sign in</a> }
        </div>
        <nav aria-label="Portal" class="-mb-1 flex w-full flex-wrap gap-1 text-sm">
          @for (l of links; track l.path) {
            <a [routerLink]="l.path" routerLinkActive="bg-brand/10 font-semibold" [routerLinkActiveOptions]="{ exact: l.exact }" class="rounded-lg px-3 py-2 hover:bg-brand/5">{{ l.label }}</a>
          }
        </nav>
      </div>
    </header>
    <main id="portal-main" class="mx-auto max-w-6xl space-y-6 px-4 py-6"><router-outlet /></main>
    <footer class="mt-8 border-t border-line py-6 text-center text-xs text-muted">&copy; {{ year }} {{ branding.churchName() }}</footer>`,
})
export class PortalLayout {
  protected readonly branding = inject(BrandingService);
  protected readonly auth = inject(AuthService);
  protected readonly theme = inject(ThemeService);
  protected readonly year = new Date().getFullYear();
  protected readonly links = [
    { label: 'Home', path: '/', exact: true }, { label: 'Events', path: '/events', exact: false }, { label: 'News', path: '/news', exact: false },
    { label: 'Gallery and live', path: '/gallery', exact: false }, { label: 'Stories', path: '/stories', exact: false }, { label: 'Sermons', path: '/sermons', exact: false }, { label: 'Prayer requests', path: '/pray', exact: false }, { label: 'Departments', path: '/departments', exact: false }, { label: 'Search', path: '/search', exact: false },
  ];
}
