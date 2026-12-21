import { CurrencyPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { errorMessage } from '../../shared/util/errors';
import { FinanceApi, MinistryFinance } from './finance.api';

/** Budget vs spent for a ministry's approved budgets. Shown to those with finance access to that ministry. */
@Component({
  selector: 'app-ministry-finance',
  imports: [CurrencyPipe, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="card p-5">
      <h3 class="font-semibold">Budget and spending</h3>
      @if (loading()) { <div class="skeleton mt-3 h-20"></div> }
      @else if (error()) { <p class="mt-3 text-sm text-danger" role="alert">{{ error() }}</p> }
      @else if (m(); as d) {
        <dl class="mt-3 grid gap-4 text-sm sm:grid-cols-3">
          <div><dt class="text-muted">Approved</dt><dd class="text-xl font-bold">{{ d.approved | currency: d.currency : 'symbol-narrow' : '1.0-2' }}</dd></div>
          <div><dt class="text-muted">Spent</dt><dd class="text-xl font-bold">{{ d.spent | currency: d.currency : 'symbol-narrow' : '1.0-2' }}</dd></div>
          <div><dt class="text-muted">Remaining</dt><dd class="text-xl font-bold" [class.text-danger]="d.remaining < 0">{{ d.remaining | currency: d.currency : 'symbol-narrow' : '1.0-2' }}</dd></div>
        </dl>
        <ul class="mt-4 divide-y divide-line text-sm">
          @for (r of d.activities; track r.activityId) {
            <li class="flex flex-wrap items-center justify-between gap-2 py-2">
              <a [routerLink]="['/activities', r.activityId]" class="text-brand hover:underline dark:text-white">{{ r.activityTitle }}</a>
              <span [class.text-danger]="r.overspent">{{ r.spent | currency: d.currency : 'symbol-narrow' : '1.0-2' }} of {{ r.approved | currency: d.currency : 'symbol-narrow' : '1.0-2' }}</span>
            </li>
          } @empty { <li class="py-3 text-muted">No approved budgets yet.</li> }
        </ul>
      }
    </div>`,
})
export class MinistryFinancePanel {
  readonly ministryId = input.required<string>();
  private readonly api = inject(FinanceApi);
  protected readonly m = signal<MinistryFinance | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);

  constructor() {
    effect(() => {
      this.loading.set(true);
      this.api.ministry(this.ministryId()).subscribe({ next: d => { this.m.set(d); this.loading.set(false); }, error: e => { this.error.set(errorMessage(e)); this.loading.set(false); } });
    });
  }
}
