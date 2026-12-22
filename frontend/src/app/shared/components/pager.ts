import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';

/** Rows shown per page in every table. */
export const PAGE_SIZE = 10;

/** One page of an in-memory list (for tables whose data is already fully loaded). */
export function slicePage<T>(items: readonly T[], page: number, size = PAGE_SIZE): T[] {
  return items.slice(page * size, page * size + size);
}

/** The same pager for every table: "Showing 1-10 of 42" with Previous and Next. `page` is zero-based. */
@Component({
  selector: 'app-pager',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav class="flex flex-wrap items-center justify-between gap-2 text-sm" aria-label="Pagination">
      <span class="text-muted">{{ summary() }}</span>
      <div class="flex items-center gap-2">
        <button type="button" class="btn-ghost" [disabled]="page() === 0" (click)="pageChange.emit(page() - 1)">Previous</button>
        <span>Page {{ page() + 1 }} of {{ pages() }}</span>
        <button type="button" class="btn-ghost" [disabled]="page() + 1 >= pages()" (click)="pageChange.emit(page() + 1)">Next</button>
      </div>
    </nav>`,
})
export class Pager {
  readonly page = input.required<number>();
  readonly total = input.required<number>();
  readonly size = input(PAGE_SIZE);
  readonly noun = input('result');
  readonly pageChange = output<number>();

  protected readonly pages = computed(() => Math.max(1, Math.ceil(this.total() / this.size())));
  protected readonly summary = computed(() => {
    const t = this.total();
    if (t === 0) return `No ${this.noun()}s`;
    const from = this.page() * this.size() + 1;
    const to = Math.min(t, from + this.size() - 1);
    return `Showing ${from}-${to} of ${t} ${this.noun()}${t === 1 ? '' : 's'}`;
  });
}
