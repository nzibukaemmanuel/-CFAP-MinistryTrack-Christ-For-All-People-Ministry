import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { BrandingService } from '../../core/services/branding.service';
import { SystemStatusService } from '../../core/services/system-status.service';

/** Landing page. Shows only real, live information: configured branding and actual API/database health. */
@Component({
  selector: 'app-overview',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-4xl space-y-6">
      <div>
        <h2 class="text-2xl font-bold">Welcome to {{ branding.appName() }}</h2>
        <p class="mt-1 text-muted">
          A ministry management and activity monitoring platform for {{ branding.churchName() }}.
        </p>
      </div>

      <div class="grid gap-4 sm:grid-cols-3">
        <div class="rounded-xl border border-line bg-surface p-4">
          <div class="text-xs uppercase tracking-wide text-muted">Organization</div>
          <div class="mt-1 font-semibold">{{ branding.abbreviation() }}</div>
        </div>
        <div class="rounded-xl border border-line bg-surface p-4">
          <div class="text-xs uppercase tracking-wide text-muted">Reporting currency</div>
          <div class="mt-1 font-semibold">{{ branding.currency() }}</div>
        </div>
        <div class="rounded-xl border border-line bg-surface p-4" aria-live="polite">
          <div class="text-xs uppercase tracking-wide text-muted">API and database</div>
          @switch (status()) {
            @case ('UP') { <div class="mt-1 font-semibold text-success">Operational</div> }
            @case ('DOWN') { <div class="mt-1 font-semibold text-danger">Unavailable</div> }
            @default { <div class="skeleton mt-2 h-5 w-24" aria-label="Checking status"></div> }
          }
        </div>
      </div>

      <div class="rounded-xl border border-line bg-surface p-4 text-sm text-muted">
        Sign-in, ministries, activity planning and the other modules are delivered in the following phases.
      </div>
    </section>`,
})
export class Overview {
  protected readonly branding = inject(BrandingService);
  protected readonly status = toSignal(inject(SystemStatusService).apiStatus());
}
