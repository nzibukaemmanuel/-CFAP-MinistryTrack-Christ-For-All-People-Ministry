import { Pager, slicePage } from '../../shared/components/pager';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { errorMessage } from '../../shared/util/errors';
import { OutreachApi, Summary, TYPE_LABEL } from './outreach.api';

/** Church-wide outreach and spiritual-development totals, for church leadership. */
@Component({
  selector: 'app-outreach-overview',
  imports: [Pager],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-5">
      <div><h2 class="text-2xl font-bold">Outreach and spiritual development</h2><p class="text-sm text-muted">Aggregate figures reported by departments. No individual is identified.</p></div>
      @if (loading()) { <div class="skeleton h-40"></div> }
      @else if (error()) { <p role="alert" class="text-danger">{{ error() }}</p> }
      @else if (s(); as d) {
        <ul class="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          @for (t of d.totals; track t.indicator) {
            <li class="card p-4"><p class="text-sm text-muted">{{ t.label }}</p><p class="text-2xl font-bold">{{ t.quantity }}</p><p class="text-xs text-muted">{{ typeLabel[t.type] }} · {{ t.records }} record{{ t.records === 1 ? '' : 's' }}</p></li>
          } @empty { <li class="text-muted">No figures have been reported yet.</li> }
        </ul>
        <div class="card overflow-x-auto">
          <table class="w-full text-left text-sm">
            <caption class="sr-only">Figures by department</caption>
            <thead class="border-b border-line text-xs uppercase text-muted"><tr><th scope="col" class="p-3">Department</th><th scope="col" class="p-3">Indicator</th><th scope="col" class="p-3 text-right">Total</th></tr></thead>
            <tbody>
              @for (r of rows(d.byMinistry); track r.ministryId + r.indicator) { <tr class="border-b border-line last:border-0"><td class="p-3">{{ r.ministryName }}</td><td class="p-3">{{ r.label }}</td><td class="p-3 text-right">{{ r.quantity }}</td></tr> }
              @empty { <tr><td colspan="3" class="p-6 text-center text-muted">Nothing to show.</td></tr> }
            </tbody>
          </table>
          <div class="border-t border-line p-3"><app-pager [page]="rowPage()" [total]="d.byMinistry.length" noun="row" (pageChange)="rowPage.set($event)" /></div>
        </div>
      }
    </section>`,
})
export class OutreachOverview {
  protected readonly typeLabel = TYPE_LABEL;
  protected readonly s = signal<Summary | null>(null);
  protected readonly rowPage = signal(0);
  protected rows<T>(all: T[]): T[] { return slicePage(all, this.rowPage()); }
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);

  constructor() {
    inject(OutreachApi).churchSummary().subscribe({ next: d => { this.s.set(d); this.loading.set(false); }, error: e => { this.error.set(errorMessage(e)); this.loading.set(false); } });
  }
}
