import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { BrandingService } from '../../core/services/branding.service';
import { NAV_ITEMS } from '../../core/navigation';
import { Logo } from '../../shared/components/logo/logo';

@Component({
  selector: 'app-sidebar',
  imports: [RouterLink, RouterLinkActive, Logo],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav aria-label="Main navigation"
         class="flex h-full flex-col border-r border-line bg-surface transition-[width] duration-200"
         [class.w-64]="!collapsed()" [class.w-[4.5rem]]="collapsed()">
      <div class="flex h-16 items-center gap-3 px-4 border-b border-line">
        <app-logo [size]="34" />
        @if (!collapsed()) {
          <div class="min-w-0 leading-tight">
            <div class="truncate text-sm font-bold text-brand dark:text-white">{{ branding.abbreviation() }}</div>
            <div class="truncate text-xs text-muted">MinistryTrack</div>
          </div>
        }
      </div>
      <ul class="flex-1 space-y-1 p-3">
        @for (item of items(); track item.path) {
          <li>
            <a [routerLink]="item.path" routerLinkActive="bg-brand/10 text-brand dark:text-white font-semibold"
               [attr.title]="collapsed() ? item.label : null" (click)="navigated.emit()"
               class="flex items-center gap-3 rounded-lg px-3 py-2.5 text-sm text-muted hover:bg-brand/5 hover:text-ink">
              <svg class="h-5 w-5 shrink-0" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"
                   stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path [attr.d]="item.icon"/></svg>
              @if (!collapsed()) { <span>{{ item.label }}</span> }
              @else { <span class="sr-only">{{ item.label }}</span> }
            </a>
          </li>
        }
      </ul>
    </nav>`,
})
export class Sidebar {
  protected readonly branding = inject(BrandingService);
  private readonly auth = inject(AuthService);
  protected readonly items = computed(() => NAV_ITEMS.filter(i => this.auth.hasAnyPermission(i.permissions ?? [])));
  readonly collapsed = input(false);
  readonly navigated = output<void>();
}
