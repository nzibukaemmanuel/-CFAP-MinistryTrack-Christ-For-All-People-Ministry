import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { errorMessage } from '../../shared/util/errors';
import { Budget, ExpenseCategory, Expenditure, FinanceApi } from './finance.api';

/** Request (or edit a draft of) a budget for an activity. */
@Component({
  selector: 'app-budget-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.budget ? 'Edit budget request' : 'Request a budget' }}</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content>
        @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="space-y-4">
          <div class="field"><label for="b-amt">Requested amount ({{ data.currency }})</label>
            <input id="b-amt" type="number" min="0" step="0.01" formControlName="requestedAmount" class="input" [class.invalid]="invalid('requestedAmount')" />
            @if (invalid('requestedAmount')) { <p class="field-error">Enter an amount of zero or more.</p> }</div>
          <div class="field"><label for="b-just">Justification</label>
            <textarea id="b-just" rows="4" formControlName="justification" class="input" [class.invalid]="invalid('justification')"></textarea>
            @if (invalid('justification')) { <p class="field-error">Explain what the money is for (max 4000 characters).</p> }</div>
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">Save</button>
      </mat-dialog-actions>
    </form>`,
})
export class BudgetDialog {
  protected readonly data = inject<{ activityId: string; currency: string; budget?: Budget }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<BudgetDialog, Budget>);
  private readonly api = inject(FinanceApi);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    requestedAmount: [this.data.budget?.requestedAmount ?? (null as number | null), [Validators.required, Validators.min(0)]],
    justification: [this.data.budget?.justification ?? '', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(4000)]],
  });

  protected invalid(name: 'requestedAmount' | 'justification'): boolean { const c = this.form.controls[name]; return c.invalid && (c.touched || c.dirty); }

  protected save(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.saving.set(true);
    const body = { requestedAmount: this.form.controls.requestedAmount.value as number, justification: this.form.controls.justification.value.trim() };
    const call = this.data.budget ? this.api.updateBudget(this.data.budget.id, body) : this.api.createBudget(this.data.activityId, body);
    call.subscribe({ next: b => this.ref.close(b), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); } });
  }
}

/** Approve (optionally for a different amount) or reject a submitted budget. */
@Component({
  selector: 'app-budget-decision-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Decide budget for {{ data.budget.activityTitle }}</h2>
    <form [formGroup]="form" (submit)="$event.preventDefault()" novalidate>
      <mat-dialog-content>
        @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <p class="mb-3 text-sm text-muted">Requested: {{ data.budget.requestedAmount }} {{ data.currency }}. {{ data.budget.justification }}</p>
        <div class="space-y-4">
          <div class="field"><label for="d-amt">Approved amount ({{ data.currency }})</label>
            <input id="d-amt" type="number" min="0" step="0.01" formControlName="approvedAmount" class="input" [class.invalid]="form.controls.approvedAmount.invalid" /></div>
          <div class="field"><label for="d-com">Comments</label>
            <textarea id="d-com" rows="3" formControlName="comments" class="input" [class.invalid]="needComments()"></textarea>
            @if (needComments()) { <p class="field-error">Comments are required when rejecting.</p> }</div>
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="button" class="btn-danger" [disabled]="saving()" (click)="decide('REJECT')">Reject</button>
        <button type="button" class="btn-primary" [disabled]="saving()" (click)="decide('APPROVE')">Approve</button>
      </mat-dialog-actions>
    </form>`,
})
export class BudgetDecisionDialog {
  protected readonly data = inject<{ budget: Budget; currency: string }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<BudgetDecisionDialog, Budget>);
  private readonly api = inject(FinanceApi);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly tried = signal(false);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    approvedAmount: [this.data.budget.requestedAmount as number | null, [Validators.min(0)]],
    comments: [''],
  });

  protected needComments(): boolean { return this.tried() && !this.form.controls.comments.value.trim(); }

  protected decide(outcome: 'APPROVE' | 'REJECT'): void {
    this.tried.set(outcome === 'REJECT');
    const comments = this.form.controls.comments.value.trim();
    if (outcome === 'REJECT' && !comments) return;
    if (outcome === 'APPROVE' && this.form.controls.approvedAmount.invalid) return;
    this.saving.set(true);
    const amount = outcome === 'APPROVE' ? this.form.controls.approvedAmount.value : null;
    this.api.decide(this.data.budget.id, outcome, amount, comments || null).subscribe({
      next: b => this.ref.close(b), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}

/** Record money spent against the approved budget. Going over it requires an explanation (also enforced by the server). */
@Component({
  selector: 'app-expenditure-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Record spending</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content>
        @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <p class="mb-3 text-sm text-muted">Remaining budget: {{ data.remaining }} {{ data.currency }}.</p>
        <div class="grid gap-4 sm:grid-cols-2">
          <div class="field"><label for="e-cat">Category</label>
            <select id="e-cat" formControlName="categoryId" class="input" [class.invalid]="invalid('categoryId')">
              <option value="">Select…</option>@for (c of categories(); track c.id) { @if (c.active) { <option [value]="c.id">{{ c.name }}</option> } }</select>
            @if (invalid('categoryId')) { <p class="field-error">Choose a category.</p> }</div>
          <div class="field"><label for="e-amt">Amount ({{ data.currency }})</label>
            <input id="e-amt" type="number" min="0.01" step="0.01" formControlName="amount" class="input" [class.invalid]="invalid('amount')" />
            @if (invalid('amount')) { <p class="field-error">Enter an amount greater than zero.</p> }</div>
          <div class="field"><label for="e-date">Date spent</label>
            <input id="e-date" type="date" [max]="today" formControlName="spentOn" class="input" [class.invalid]="invalid('spentOn')" />
            @if (invalid('spentOn')) { <p class="field-error">Enter the date (not in the future).</p> }</div>
          <div class="field"><label for="e-ref">Payment reference (optional)</label>
            <input id="e-ref" formControlName="paymentReference" class="input" maxlength="120" /></div>
        </div>
        <div class="field mt-4"><label for="e-desc">Description</label>
          <input id="e-desc" formControlName="description" class="input" [class.invalid]="invalid('description')" />
          @if (invalid('description')) { <p class="field-error">Describe what was bought.</p> }</div>
        @if (over()) {
          <div class="field mt-4"><label for="e-over">Overspend explanation</label>
            <textarea id="e-over" rows="3" formControlName="overspendExplanation" class="input" [class.invalid]="invalid('overspendExplanation')"></textarea>
            <p class="text-xs text-warning">This amount exceeds the remaining approved budget, so an explanation is required.</p>
            @if (invalid('overspendExplanation')) { <p class="field-error">Explain the overspend.</p> }</div>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">Record</button>
      </mat-dialog-actions>
    </form>`,
})
export class ExpenditureDialog {
  protected readonly data = inject<{ activityId: string; currency: string; remaining: number }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<ExpenditureDialog, Expenditure>);
  private readonly api = inject(FinanceApi);
  protected readonly categories = signal<ExpenseCategory[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    categoryId: ['', Validators.required],
    amount: [null as number | null, [Validators.required, Validators.min(0.01)]],
    spentOn: [this.today, Validators.required],
    description: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(1000)]],
    paymentReference: [''],
    overspendExplanation: [''],
  });

  constructor() {
    this.api.categories().subscribe({ next: c => this.categories.set(c), error: e => this.error.set(errorMessage(e)) });
  }

  protected over(): boolean { return (this.form.controls.amount.value ?? 0) > this.data.remaining; }
  protected invalid(name: string): boolean {
    const c = this.form.get(name)!;
    if (name === 'overspendExplanation') return this.over() && !String(c.value ?? '').trim() && c.touched;
    return c.invalid && (c.touched || c.dirty);
  }

  protected save(): void {
    this.form.markAllAsTouched();
    const v = this.form.getRawValue();
    if (this.form.invalid || (this.over() && !v.overspendExplanation.trim())) return;
    this.saving.set(true);
    this.api.record(this.data.activityId, {
      categoryId: v.categoryId, amount: v.amount as number, spentOn: v.spentOn, description: v.description.trim(),
      paymentReference: v.paymentReference.trim() || null, overspendExplanation: this.over() ? v.overspendExplanation.trim() : null,
    }).subscribe({ next: e => this.ref.close(e), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); } });
  }
}
