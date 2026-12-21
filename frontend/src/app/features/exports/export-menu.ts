import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/services/toast.service';
import { ExportDataset, ExportFormat, ExportService } from './export.service';

/** Export buttons (CSV, Excel, PDF) for one dataset. Hidden for people without the export permission. */
@Component({
  selector: 'app-export-menu',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (allowed) {
      <div class="flex items-center gap-1" role="group" [attr.aria-label]="'Export ' + label()">
        <span class="mr-1 text-xs text-muted">Export {{ label() }}</span>
        @for (f of formats; track f[0]) {
          <button type="button" class="btn-ghost !px-2 !py-1 text-xs" [disabled]="busy()" (click)="run(f[0])">{{ f[1] }}</button>
        }
      </div>
    }`,
})
export class ExportMenu {
  readonly dataset = input.required<ExportDataset>();
  readonly label = input('data');
  readonly ministryId = input<string | null>(null);
  private readonly exports = inject(ExportService);
  private readonly toast = inject(ToastService);
  protected readonly allowed = inject(AuthService).hasPermission('EXPORT_DATA');
  protected readonly busy = signal(false);
  protected readonly formats: [ExportFormat, string][] = [['csv', 'CSV'], ['xlsx', 'Excel'], ['pdf', 'PDF']];

  protected run(format: ExportFormat): void {
    this.busy.set(true);
    this.exports.download(this.dataset(), format, this.ministryId()).subscribe({
      next: () => { this.busy.set(false); this.toast.success('Export downloaded.'); },
      error: () => { this.busy.set(false); this.toast.error('The export could not be created. You may not have access to it.'); },
    });
  }
}
