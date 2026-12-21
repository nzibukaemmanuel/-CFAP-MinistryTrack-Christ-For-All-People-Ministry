import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { BrandingService } from '../../core/services/branding.service';

@Component({
  selector: 'app-footer',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <footer class="border-t border-line bg-surface px-4 py-3 text-xs text-muted">
      &copy; {{ year }} {{ branding.churchName() }} ({{ branding.abbreviation() }}) &middot; {{ branding.appName() }}
    </footer>`,
})
export class Footer {
  protected readonly branding = inject(BrandingService);
  protected readonly year = new Date().getFullYear();
}
