import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { BrandingService } from '../../core/services/branding.service';
import { Logo } from '../../shared/components/logo/logo';

/** Centered layout for sign-in and password pages. */
@Component({
  selector: 'app-public-layout',
  imports: [RouterOutlet, Logo],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="flex min-h-screen items-center justify-center p-4">
      <div class="w-full max-w-md">
        <div class="mb-6 flex flex-col items-center text-center">
          <app-logo [size]="104" />
          <h1 class="mt-3 text-2xl font-bold">{{ branding.appName() }}</h1>
          <p class="text-sm text-muted">{{ branding.churchName() }}</p>
        </div>
        <div class="card p-6 shadow-sm"><router-outlet /></div>
      </div>
    </main>`,
})
export class PublicLayout {
  protected readonly branding = inject(BrandingService);
}
