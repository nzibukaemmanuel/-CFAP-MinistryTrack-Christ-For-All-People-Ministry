import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { PageResponse } from '../../core/models/api.models';
import { ToastService } from '../../core/services/toast.service';
import { PAGE_SIZE, Pager } from '../../shared/components/pager';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { errorMessage } from '../../shared/util/errors';
import { ReasonDialog } from '../portal/reason-dialog';
import { CareApi, CareItem, CareKind, CareOwner, KIND_LABEL } from './care.api';
import { CareDetailDialog, CareFormDialog } from './care-dialogs';

const VIEWS: [string, string][] = [['mine', 'Assigned to me'], ['open', 'All open'], ['overdue', 'Overdue'], ['closed', 'Done and cancelled']];

/** Visitor follow-up, care visits and prayer needs, each with an owner and a due date. */
@Component({
  selector: 'app-care-page',
  imports: [DatePipe, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-6xl space-y-4">
      <div class="flex flex-wrap items-end justify-between gap-3">
        <div><h2 class="text-2xl font-bold">Pastoral care</h2><p class="text-sm text-muted">Follow up visitors and care for members. Every item has an owner and a due date. Keep these in confidence.</p></div>
        <button type="button" class="btn-primary" (click)="edit()">New care item</button>
      </div>
      <div role="tablist" class="flex flex-wrap gap-1 border-b border-line">
        @for (v of views; track v[0]) {
          <button type="button" role="tab" [attr.aria-selected]="view() === v[0]" (click)="switchView(v[0])"
                  class="-mb-px border-b-2 px-4 py-2 text-sm" [class.border-brand]="view() === v[0]" [class.font-semibold]="view() === v[0]" [class.border-transparent]="view() !== v[0]">{{ v[1] }}</button>
        }
      </div>
      <div class="field max-w-xs"><label for="care-kind">Type</label>
        <select id="care-kind" class="input" (change)="switchKind($any($event.target).value)"><option value="">All types</option>@for (k of kinds; track k[0]) { <option [value]="k[0]">{{ k[1] }}</option> }</select></div>
      @if (error()) { <p role="alert" class="text-sm text-danger">{{ error() }}</p> }
      <div class="card overflow-x-auto">
        <table class="w-full text-left text-sm">
          <caption class="sr-only">Care items</caption>
          <thead><tr class="border-b border-line text-xs uppercase text-muted"><th scope="col" class="p-3">Person</th><th scope="col" class="p-3">Type</th><th scope="col" class="p-3">Owner</th><th scope="col" class="p-3">Due</th><th scope="col" class="p-3">Status</th><th scope="col" class="p-3 text-right">Actions</th></tr></thead>
          <tbody>
            @for (i of page()?.items; track i.id) {
              <tr class="border-b border-line last:border-0">
                <td class="p-3"><button type="button" class="font-medium underline" (click)="open(i)">{{ i.personName }}</button><div class="max-w-xs truncate text-xs text-muted">{{ i.summary }}</div></td>
                <td class="p-3">{{ kindLabel(i.kind) }}</td><td class="p-3">{{ i.ownerName }}</td>
                <td class="p-3 whitespace-nowrap">{{ i.dueOn | date: 'mediumDate' }}@if (i.overdue) { <span class="badge ml-1 bg-danger/15 text-danger">Overdue</span> }</td>
                <td class="p-3"><span class="badge">{{ i.status === 'OPEN' ? 'Open' : i.status === 'DONE' ? 'Done' : 'Cancelled' }}</span></td>
                <td class="p-3 text-right"><app-row-actions [items]="actions(i)" [label]="'Actions for ' + i.personName" /></td>
              </tr>
            } @empty { <tr><td colspan="6" class="p-6 text-center text-muted">Nothing here.</td></tr> }
          </tbody>
        </table>
        @if (page(); as p) { <div class="border-t border-line p-3"><app-pager [page]="p.page" [total]="p.totalItems" noun="item" (pageChange)="go($event)" /></div> }
      </div>
    </section>`,
})
export class CarePage {
  /** Optional ?view= from a dashboard link. */
  readonly viewParam = input<string | undefined>(undefined, { alias: 'view' });
  private readonly api = inject(CareApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);
  protected readonly views = VIEWS;
  protected readonly kinds = Object.entries(KIND_LABEL) as [CareKind, string][];
  protected readonly view = signal('mine');
  protected readonly kind = signal('');
  protected readonly page = signal<PageResponse<CareItem> | null>(null);
  protected readonly error = signal<string | null>(null);
  private owners: CareOwner[] = [];
  private pageNo = 0;

  constructor() {
    queueMicrotask(() => { const v = this.viewParam(); if (v && VIEWS.some(x => x[0] === v)) this.view.set(v); this.load(); });
    this.api.owners().subscribe({ next: o => this.owners = o });
  }

  protected kindLabel(k: CareKind): string { return KIND_LABEL[k]; }
  protected switchView(v: string): void { this.view.set(v); this.pageNo = 0; this.load(); }
  protected switchKind(k: string): void { this.kind.set(k); this.pageNo = 0; this.load(); }
  protected go(p: number): void { this.pageNo = p; this.load(); }

  protected actions(i: CareItem): RowAction[] {
    const open = i.status === 'OPEN';
    return [
      { label: 'View and add notes', run: () => this.open(i) },
      { label: 'Edit or reassign', hidden: !open, run: () => this.edit(i) },
      { label: 'Mark as done', hidden: !open, run: () => this.close(i, 'DONE') },
      { label: 'Cancel this item', danger: true, hidden: !open, run: () => this.close(i, 'CANCELLED') },
      { label: 'Reopen', hidden: open, run: () => this.reopen(i) },
    ];
  }

  protected open(i: CareItem): void { this.dialog.open(CareDetailDialog, { data: { item: i }, width: '560px', maxHeight: '90vh', autoFocus: 'dialog' }).afterClosed().subscribe(() => this.load()); }

  protected edit(item?: CareItem): void {
    this.dialog.open(CareFormDialog, { data: { item, owners: this.owners }, width: '560px', maxHeight: '90vh', autoFocus: 'dialog' })
      .afterClosed().subscribe(ok => { if (ok) { this.toast.success('Saved.'); this.load(); } });
  }

  private close(i: CareItem, status: 'DONE' | 'CANCELLED'): void {
    this.dialog.open(ReasonDialog, { data: { title: status === 'DONE' ? 'Mark as done' : 'Cancel this item', label: status === 'DONE' ? 'What was the outcome?' : 'Why is it cancelled?', confirm: 'Save' }, width: '440px', autoFocus: 'dialog' })
      .afterClosed().subscribe((text: string | undefined) => {
        if (text) this.api.close(i.id, status, text).subscribe({ next: () => { this.toast.success('Saved.'); this.load(); }, error: e => this.toast.error(errorMessage(e)) });
      });
  }

  private reopen(i: CareItem): void { this.api.reopen(i.id).subscribe({ next: () => { this.toast.success('Reopened.'); this.load(); }, error: e => this.toast.error(errorMessage(e)) }); }

  private load(): void {
    this.error.set(null);
    this.api.list(this.view(), this.kind(), this.pageNo, PAGE_SIZE).subscribe({ next: p => this.page.set(p), error: e => this.error.set(errorMessage(e)) });
  }
}
