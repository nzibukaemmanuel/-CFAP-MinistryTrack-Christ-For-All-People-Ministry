import { ChangeDetectionStrategy, Component, HostListener, signal } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Footer } from '../footer/footer';
import { Header } from '../header/header';
import { Sidebar } from '../sidebar/sidebar';

const MOBILE_QUERY = '(max-width: 1023px)';

@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, Sidebar, Header, Footer],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a href="#main" class="sr-only focus:not-sr-only focus:absolute focus:z-50 focus:m-2 focus:rounded focus:bg-surface focus:p-2">Skip to content</a>
    <div class="flex h-screen overflow-hidden">
      <!-- Desktop: collapsible rail. Mobile: off-canvas drawer. -->
      <div class="hidden lg:block"><app-sidebar [collapsed]="collapsed()" /></div>
      @if (drawerOpen()) {
        <div class="fixed inset-0 z-40 lg:hidden" role="dialog" aria-modal="true" aria-label="Navigation menu">
          <button type="button" class="absolute inset-0 bg-black/50" aria-label="Close menu" (click)="drawerOpen.set(false)"></button>
          <div class="absolute inset-y-0 left-0"><app-sidebar (navigated)="drawerOpen.set(false)" /></div>
        </div>
      }
      <div class="flex min-w-0 flex-1 flex-col">
        <app-header (menuToggle)="toggleMenu()" />
        <main id="main" tabindex="-1" class="flex-1 overflow-y-auto p-4 sm:p-6"><router-outlet /></main>
        <app-footer />
      </div>
    </div>`,
})
export class Shell {
  protected readonly collapsed = signal(false);
  protected readonly drawerOpen = signal(false);

  protected toggleMenu(): void {
    if (window.matchMedia(MOBILE_QUERY).matches) this.drawerOpen.update(v => !v);
    else this.collapsed.update(v => !v);
  }

  @HostListener('document:keydown.escape')
  protected onEscape(): void {
    this.drawerOpen.set(false);
  }
}
