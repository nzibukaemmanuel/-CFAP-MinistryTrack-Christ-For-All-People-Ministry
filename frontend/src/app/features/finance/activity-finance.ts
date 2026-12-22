import { CurrencyPipe, DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { ToastService } from '../../core/services/toast.service';
import { Pager, slicePage } from '../../shared/components/pager';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { errorMessage } from '../../shared/util/errors';
import { TextPromptData, TextPromptDialog, TextPromptResult } from '../activities/activity-dialogs';
import { BudgetDecisionDialog, BudgetDialog, ExpenditureDialog } from './finance-dialogs';
import { ActivityFinance, BUDGET_STATUS_CLASS, BUDGET_STATUS_LABEL, Budget, Expenditure, FinanceApi } from './finance.api';

/** Budget requests, spending and the budget-vs-spent summary for one activity. Only rendered for people with a finance role. */
@Component({
  selector: 'app-activity-finance',
  imports: [CurrencyPipe, DatePipe, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="card">
      <div class="flex items-center justify-between border-b border-line p-4">
        <h3 class="font-semibold">Budget and spending</h3>
        <div class="flex gap-2">
          @if (f()?.canRequestBudget) { <button type="button" class="btn-primary" (click)="request()">Request budget</button> }
          @if (f()?.canRecordExpenditure) { <button type="button" class="btn-primary" (click)="spend()">Record spending</button> }
        </div>
      </div>
      @if (loading()) { <div class="skeleton m-4 h-24"></div> }
      @else if (error()) { <p class="p-4 text-sm text-danger" role="alert">{{ error() }}</p> }
      @else if (f(); as d) {
        <dl class="grid gap-4 p-4 text-sm sm:grid-cols-3">
          <div><dt class="text-muted">Approved budget</dt><dd class="text-xl font-bold">{{ d.approved | currency: d.currency : 'symbol-narrow' : '1.0-2' }}</dd></div>
          <div><dt class="text-muted">Spent</dt><dd class="text-xl font-bold">{{ d.spent | currency: d.currency : 'symbol-narrow' : '1.0-2' }}</dd></div>
          <div><dt class="text-muted">Remaining</dt>
            <dd class="text-xl font-bold" [class.text-danger]="d.overspent">{{ d.remaining | currency: d.currency : 'symbol-narrow' : '1.0-2' }}</dd>
            @if (d.overspent) { <p class="text-xs text-danger">Over budget</p> }</div>
        </dl>
        <h4 class="border-t border-line px-4 pt-3 text-sm font-semibold">Budget requests</h4>
        <ul class="divide-y divide-line text-sm">
          @for (b of d.budgets; track b.id) {
            <li class="space-y-1 p-3">
              <div class="flex flex-wrap items-center justify-between gap-2">
                <span>{{ b.requestedAmount | currency: d.currency : 'symbol-narrow' : '1.0-2' }} requested by {{ b.requestedBy.name }}
                  @if (b.approvedAmount !== undefined && b.approvedAmount !== null) { · approved {{ b.approvedAmount | currency: d.currency : 'symbol-narrow' : '1.0-2' }} }</span>
                <span class="flex items-center gap-2"><span class="badge" [class]="cls[b.status]">{{ label[b.status] }}</span>
                  <app-row-actions [items]="budgetActions(b)" label="Actions for this budget request" /></span>
              </div>
              <p class="text-muted">{{ b.justification }}</p>
              @if (b.decisionComments) { <p class="text-muted">Decision note: {{ b.decisionComments }}</p> }
            </li>
          } @empty { <li class="p-4 text-muted">No budget has been requested for this activity.</li> }
        </ul>
        <h4 class="border-t border-line px-4 pt-3 text-sm font-semibold">Spending</h4>
        <div class="overflow-x-auto">
          <table class="w-full text-left text-sm">
            <caption class="sr-only">Recorded spending</caption>
            <thead class="border-b border-line text-xs uppercase text-muted"><tr>
              <th scope="col" class="p-3">Date</th><th scope="col" class="p-3">Category</th><th scope="col" class="p-3">Description</th>
              <th scope="col" class="p-3 text-right">Amount</th><th scope="col" class="p-3">Recorded by</th><th scope="col" class="p-3"><span class="sr-only">Actions</span></th></tr></thead>
            <tbody>
              @for (e of spendRows(d.expenditures); track e.id) {
                <tr class="border-b border-line last:border-0" [class.opacity-60]="e.voided">
                  <td class="p-3 whitespace-nowrap">{{ e.spentOn | date: 'mediumDate' }}</td><td class="p-3">{{ e.categoryName }}</td>
                  <td class="p-3">{{ e.description }}
                    @if (e.paymentReference) { <span class="text-muted"> · ref {{ e.paymentReference }}</span> }
                    @if (e.overspendExplanation) { <p class="text-xs text-warning">Overspend: {{ e.overspendExplanation }}</p> }
                    @if (e.receiptName) { <p class="text-xs text-muted">Receipt: {{ e.receiptName }}</p> }
                    @if (e.voided) { <p class="text-xs text-danger">Voided by {{ e.voidedBy?.name }}: {{ e.voidReason }}</p> }</td>
                  <td class="p-3 text-right" [class.line-through]="e.voided">{{ e.amount | currency: d.currency : 'symbol-narrow' : '1.0-2' }}</td>
                  <td class="p-3">{{ e.recordedBy.name }}</td>
                  <td class="p-3 text-right"><app-row-actions [items]="spendActions(e)" label="Actions for this spending entry" /></td>
                </tr>
              } @empty { <tr><td colspan="6" class="p-4 text-muted">No spending has been recorded.</td></tr> }
            </tbody>
          </table>
        </div>
        <div class="border-t border-line p-3"><app-pager [page]="spendPage()" [total]="d.expenditures.length" noun="entry" (pageChange)="spendPage.set($event)" /></div>
      }
    </div>`,
})
export class ActivityFinancePanel {
  readonly activityId = input.required<string>();
  private readonly api = inject(FinanceApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);
  protected readonly f = signal<ActivityFinance | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly label = BUDGET_STATUS_LABEL;
  protected readonly cls = BUDGET_STATUS_CLASS;

  protected readonly spendPage = signal(0);
  protected spendRows(all: Expenditure[]): Expenditure[] { return slicePage(all, this.spendPage()); }
  protected budgetActions(b: Budget): RowAction[] {
    return [
      { label: 'Edit', hidden: !b.can.edit, run: () => this.edit(b) },
      { label: 'Submit for decision', hidden: !b.can.submit, run: () => this.submit(b) },
      { label: 'Record decision', hidden: !b.can.decide, run: () => this.decide(b) },
    ];
  }
  protected spendActions(e: Expenditure): RowAction[] {
    return [
      { label: 'View receipt', hidden: !e.receiptName, run: () => this.receipt(e) },
      { label: 'Attach receipt', hidden: !!e.receiptName || !e.canAttachReceipt, run: () => this.pickReceipt(e) },
      { label: 'Void spending', danger: true, hidden: !e.canVoid, run: () => this.voidIt(e) },
    ];
  }
  /** Opens the file picker for a receipt (the menu item has no visible file field of its own). */
  private pickReceipt(e: Expenditure): void {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = '.pdf,.png,.jpg,.jpeg';
    input.addEventListener('change', ev => this.attach(e, ev));
    input.click();
  }

  constructor() { effect(() => this.load(this.activityId())); }

  protected load(id: string): void {
    this.loading.set(true);
    this.api.activity(id).subscribe({ next: d => { this.f.set(d); this.error.set(null); this.loading.set(false); }, error: e => { this.error.set(errorMessage(e)); this.loading.set(false); } });
  }

  private reload(msg: string): void { this.toast.success(msg); this.load(this.activityId()); }

  protected request(): void {
    this.dialog.open(BudgetDialog, { data: { activityId: this.activityId(), currency: this.f()!.currency }, width: '480px' }).afterClosed()
      .subscribe((b: Budget | undefined) => b && this.reload('Budget drafted. Submit it when ready.'));
  }
  protected edit(b: Budget): void {
    this.dialog.open(BudgetDialog, { data: { activityId: this.activityId(), currency: this.f()!.currency, budget: b }, width: '480px' }).afterClosed()
      .subscribe((r: Budget | undefined) => r && this.reload('Budget updated.'));
  }
  protected submit(b: Budget): void {
    this.api.submitBudget(b.id).subscribe({ next: () => this.reload('Budget submitted for a decision.'), error: e => this.toast.error(errorMessage(e)) });
  }
  protected decide(b: Budget): void {
    this.dialog.open(BudgetDecisionDialog, { data: { budget: b, currency: this.f()!.currency }, width: '480px' }).afterClosed()
      .subscribe((r: Budget | undefined) => r && this.reload('Decision recorded.'));
  }
  protected spend(): void {
    this.dialog.open(ExpenditureDialog, { data: { activityId: this.activityId(), currency: this.f()!.currency, remaining: this.f()!.remaining }, width: '560px' }).afterClosed()
      .subscribe((r: Expenditure | undefined) => r && this.reload('Spending recorded.'));
  }
  protected receipt(e: Expenditure): void { this.api.downloadReceipt(e).subscribe({ error: err => this.toast.error(errorMessage(err)) }); }
  protected attach(e: Expenditure, ev: Event): void {
    const input = ev.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    this.api.attachReceipt(e.id, file).subscribe({ next: () => this.reload('Receipt attached.'), error: err => { input.value = ''; this.toast.error(errorMessage(err)); } });
  }
  protected voidIt(e: Expenditure): void {
    const data: TextPromptData = { title: 'Void this spending', label: 'Reason', required: true, confirmLabel: 'Void', danger: true, hint: 'The entry is kept for the record but no longer counts toward the total.' };
    this.dialog.open(TextPromptDialog, { data, width: '480px' }).afterClosed().subscribe((r: TextPromptResult | undefined) => {
      if (r) this.api.voidExpenditure(e.id, r.text).subscribe({ next: () => this.reload('Spending voided.'), error: err => this.toast.error(errorMessage(err)) });
    });
  }
}
