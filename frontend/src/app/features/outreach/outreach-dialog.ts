import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { startWith } from 'rxjs';
import { errorMessage } from '../../shared/util/errors';
import { Indicator, OutreachApi, OutreachRecord, OutreachType, TYPE_LABEL } from './outreach.api';

/** Record an aggregate outreach or spiritual-development figure. Never names individuals. */
@Component({
  selector: 'app-outreach-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Record impact</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content>
        @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <p class="mb-3 text-sm text-muted">Record totals only. Do not enter names or personal details.</p>
        <div class="grid gap-4 sm:grid-cols-2">
          <div class="field"><label for="o-type">Type</label>
            <select id="o-type" formControlName="type" class="input">@for (t of types; track t[0]) { <option [value]="t[0]">{{ t[1] }}</option> }</select></div>
          <div class="field"><label for="o-ind">Indicator</label>
            <select id="o-ind" formControlName="indicator" class="input" [class.invalid]="form.controls.indicator.invalid && form.controls.indicator.touched">
              <option value="">Select…</option>@for (i of options(); track i.code) { <option [value]="i.code">{{ i.label }}</option> }</select></div>
          <div class="field"><label for="o-from">Period start</label><input id="o-from" type="date" [max]="today" formControlName="periodStart" class="input" /></div>
          <div class="field"><label for="o-to">Period end</label><input id="o-to" type="date" [max]="today" formControlName="periodEnd" class="input" [class.invalid]="form.errors?.['order']" />
            @if (form.errors?.['order']) { <p class="field-error">The end must not be before the start.</p> }</div>
          <div class="field"><label for="o-qty">Quantity</label><input id="o-qty" type="number" min="0" formControlName="quantity" class="input" /></div>
        </div>
        <div class="field mt-4"><label for="o-nar">Narrative (optional)</label><textarea id="o-nar" rows="3" formControlName="narrative" class="input" maxlength="4000"></textarea></div>
        <label class="mt-3 flex items-center gap-2 text-sm"><input type="checkbox" formControlName="confidential" /> Confidential narrative (visible only to me and church leadership)</label>
        @if (needsNarrative()) { <p class="field-error">Provide a quantity or a narrative (a narrative is required if confidential).</p> }
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">Save</button>
      </mat-dialog-actions>
    </form>`,
})
export class OutreachDialog {
  protected readonly data = inject<{ ministryId: string; indicators: Indicator[] }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<OutreachDialog, OutreachRecord>);
  private readonly api = inject(OutreachApi);
  protected readonly types = Object.entries(TYPE_LABEL);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly tried = signal(false);
  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    type: ['OUTREACH' as OutreachType], indicator: ['', Validators.required], periodStart: [this.today, Validators.required], periodEnd: [this.today, Validators.required],
    quantity: [null as number | null, Validators.min(0)], narrative: [''], confidential: [false],
  }, { validators: g => (g.get('periodEnd')!.value < g.get('periodStart')!.value ? { order: true } : null) });
  private readonly type = toSignal(this.form.controls.type.valueChanges.pipe(startWith('OUTREACH' as OutreachType)), { initialValue: 'OUTREACH' as OutreachType });
  protected readonly options = computed(() => this.data.indicators.filter(i => i.type === this.type()));

  constructor() { this.form.controls.type.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.form.controls.indicator.setValue('')); }

  protected needsNarrative(): boolean {
    const v = this.form.getRawValue();
    return this.tried() && ((v.quantity === null && !v.narrative.trim()) || (v.confidential && !v.narrative.trim()));
  }

  protected save(): void {
    this.tried.set(true);
    this.form.markAllAsTouched();
    const v = this.form.getRawValue();
    if (this.form.invalid || this.needsNarrative()) return;
    this.saving.set(true);
    this.api.submit(this.data.ministryId, { type: v.type, indicator: v.indicator, periodStart: v.periodStart, periodEnd: v.periodEnd, quantity: v.quantity,
      narrative: v.narrative.trim() || null, confidential: v.confidential, activityId: null }).subscribe({
      next: r => this.ref.close(r), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}
