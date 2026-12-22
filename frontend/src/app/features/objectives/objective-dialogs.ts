import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { errorMessage } from '../../shared/util/errors';
import { Ministry } from '../ministries/ministries.api';
import { Indicator, IndicatorForm, IndicatorType, Measurement, MeasurementForm, ObjectiveDetail, ObjectiveForm, ObjectiveSummary, ObjectivesApi, RATING_LABEL, Rating } from './objectives.api';

const dateOrder = (g: AbstractControl): ValidationErrors | null => {
  const s = g.get('startDate')?.value, e = g.get('endDate')?.value;
  return s && e && e < s ? { order: true } : null;
};

interface ObjectiveData { ministries: Ministry[]; churchObjectives: ObjectiveSummary[]; canChurch: boolean; canMinistry: boolean; objective?: ObjectiveDetail; }

/** Create or edit an objective. Scope and ministry cannot change after creation. */
@Component({
  selector: 'app-objective-form-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.objective ? 'Edit objective' : 'New objective' }}</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content class="!pt-2">
        <div class="space-y-4">
          @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field"><label for="o-scope">Scope</label>
              <select id="o-scope" formControlName="scope" class="input">
                @if (data.canChurch) { <option value="CHURCH">Church-wide</option> }
                @if (data.canMinistry) { <option value="MINISTRY">Department</option> }
              </select></div>
            @if (form.controls.scope.value === 'MINISTRY') {
              <div class="field"><label for="o-min">Department</label>
                <select id="o-min" formControlName="ministryId" class="input" [class.invalid]="form.controls.ministryId.invalid && form.controls.ministryId.touched">
                  <option value="">Select…</option>@for (m of ministryChoices; track m.id) { <option [value]="m.id">{{ m.name }}</option> }</select>
                @if (form.controls.ministryId.invalid && form.controls.ministryId.touched) { <p class="field-error">Choose a department.</p> }</div>
            }
          </div>
          <div class="field"><label for="o-title">Title</label>
            <input id="o-title" formControlName="title" class="input" [class.invalid]="form.controls.title.invalid && form.controls.title.touched" />
            @if (form.controls.title.invalid && form.controls.title.touched) { <p class="field-error">A title is required (max 200 characters).</p> }</div>
          @if (form.controls.scope.value === 'MINISTRY') {
            <div class="field"><label for="o-parent">Supports church objective (optional)</label>
              <select id="o-parent" formControlName="parentId" class="input"><option value="">None</option>@for (c of data.churchObjectives; track c.id) { <option [value]="c.id">{{ c.title }}</option> }</select></div>
          }
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field"><label for="o-start">Start date</label><input id="o-start" type="date" formControlName="startDate" class="input" [class.invalid]="form.controls.startDate.invalid && form.controls.startDate.touched" />
              @if (form.controls.startDate.invalid && form.controls.startDate.touched) { <p class="field-error">Required.</p> }</div>
            <div class="field"><label for="o-end">End date</label><input id="o-end" type="date" formControlName="endDate" class="input" [class.invalid]="(form.controls.endDate.invalid || form.errors?.['order']) && form.controls.endDate.touched" />
              @if (form.controls.endDate.invalid && form.controls.endDate.touched) { <p class="field-error">Required.</p> }
              @else if (form.errors?.['order'] && form.controls.endDate.touched) { <p class="field-error">The end must not be before the start.</p> }</div>
          </div>
          <div class="field"><label for="o-desc">Description</label><textarea id="o-desc" rows="3" formControlName="description" class="input"></textarea></div>
          <div class="field"><label for="o-out">Expected outcomes</label><textarea id="o-out" rows="2" formControlName="expectedOutcomes" class="input"></textarea></div>
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save' }}</button>
      </mat-dialog-actions>
    </form>`,
})
export class ObjectiveFormDialog {
  protected readonly data = inject<ObjectiveData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<ObjectiveFormDialog, ObjectiveDetail>);
  private readonly api = inject(ObjectivesApi);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly o = this.data.objective;
  protected readonly ministryChoices = this.data.ministries;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    scope: [this.o?.summary.scope ?? (this.data.canChurch ? 'CHURCH' : 'MINISTRY') as 'CHURCH' | 'MINISTRY'],
    ministryId: [this.o?.summary.ministryId ?? ''],
    parentId: [this.o?.summary.parent?.id ?? ''],
    title: [this.o?.summary.title ?? '', [Validators.required, Validators.maxLength(200), Validators.pattern(/\S/)]],
    startDate: [this.o?.summary.startDate ?? '', Validators.required],
    endDate: [this.o?.summary.endDate ?? '', Validators.required],
    description: [this.o?.description ?? ''],
    expectedOutcomes: [this.o?.expectedOutcomes ?? ''],
  }, { validators: dateOrder });

  constructor() {
    if (this.o) { this.form.controls.scope.disable(); this.form.controls.ministryId.disable(); }
    this.form.controls.scope.valueChanges.subscribe(s => {
      this.form.controls.ministryId.setValidators(s === 'MINISTRY' ? [Validators.required] : []);
      this.form.controls.ministryId.updateValueAndValidity();
    });
    if (this.form.controls.scope.value === 'MINISTRY' && !this.o) this.form.controls.ministryId.setValidators([Validators.required]);
    this.form.controls.startDate.valueChanges.subscribe(() => this.form.updateValueAndValidity());
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) return;
    this.saving.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    const body: ObjectiveForm = {
      scope: v.scope, ministryId: v.scope === 'MINISTRY' ? v.ministryId || null : null, parentId: v.scope === 'MINISTRY' ? v.parentId || null : null,
      title: v.title.trim(), description: v.description.trim() || null, expectedOutcomes: v.expectedOutcomes.trim() || null, startDate: v.startDate, endDate: v.endDate,
    };
    (this.o ? this.api.update(this.o.summary.id, body) : this.api.create(body)).subscribe({
      next: d => this.ref.close(d), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}

/** Add or edit a performance indicator. */
@Component({
  selector: 'app-indicator-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.indicator ? 'Edit indicator' : 'Add indicator' }}</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content class="!pt-2">
        <div class="space-y-4">
          @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
          <div class="field"><label for="i-name">Name</label>
            <input id="i-name" formControlName="name" class="input" [class.invalid]="form.controls.name.invalid && form.controls.name.touched" />
            @if (form.controls.name.invalid && form.controls.name.touched) { <p class="field-error">A name is required.</p> }</div>
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field"><label for="i-type">How it is measured</label>
              <select id="i-type" formControlName="type" class="input">
                <option value="COUNT">Count</option><option value="PERCENTAGE">Percentage</option><option value="AMOUNT">Amount</option>
                <option value="MILESTONE">Milestone count</option><option value="QUALITATIVE">Qualitative rating</option></select></div>
            <div class="field"><label for="i-unit">Unit (optional)</label><input id="i-unit" formControlName="unit" class="input" placeholder="e.g. people, RWF" /></div>
          </div>
          @if (numeric()) {
            <div class="grid gap-4 sm:grid-cols-2">
              <div class="field"><label for="i-base">Baseline</label><input id="i-base" type="number" step="any" formControlName="baseline" class="input" /></div>
              <div class="field"><label for="i-target">Target</label>
                <input id="i-target" type="number" step="any" formControlName="target" class="input" [class.invalid]="form.controls.target.invalid && form.controls.target.touched" />
                @if (form.controls.target.invalid && form.controls.target.touched) { <p class="field-error">A target is required.</p> }</div>
            </div>
            <label class="flex items-center gap-2 text-sm"><input type="checkbox" formControlName="lowerIsBetter" /> Lower is better (the target is below the baseline)</label>
          }
          @if (data.indicator) { <label class="flex items-center gap-2 text-sm"><input type="checkbox" formControlName="active" /> Still being measured</label> }
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save' }}</button>
      </mat-dialog-actions>
    </form>`,
})
export class IndicatorDialog {
  protected readonly data = inject<{ objectiveId: string; indicator?: Indicator }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<IndicatorDialog, ObjectiveDetail>);
  private readonly api = inject(ObjectivesApi);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly i = this.data.indicator;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    name: [this.i?.name ?? '', [Validators.required, Validators.maxLength(200), Validators.pattern(/\S/)]],
    type: [this.i?.type ?? 'COUNT' as IndicatorType],
    unit: [this.i?.unit ?? ''],
    baseline: [this.i?.baseline ?? 0 as number | null],
    target: [this.i?.target ?? null as number | null],
    lowerIsBetter: [this.i?.lowerIsBetter ?? false],
    active: [this.i?.active ?? true],
  });
  protected readonly numeric = signal(this.form.controls.type.value !== 'QUALITATIVE');

  constructor() {
    if (this.i) this.form.controls.type.disable(); // the type cannot change once measurements may exist
    this.form.controls.type.valueChanges.subscribe(t => this.setNumeric(t !== 'QUALITATIVE'));
    this.setNumeric(this.numeric());
  }

  private setNumeric(n: boolean): void {
    this.numeric.set(n);
    this.form.controls.target.setValidators(n ? [Validators.required] : []);
    this.form.controls.target.updateValueAndValidity();
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) return;
    this.saving.set(true);
    const v = this.form.getRawValue();
    const body: IndicatorForm = { name: v.name.trim(), type: v.type, unit: v.unit.trim() || null, target: this.numeric() ? v.target : null,
      baseline: this.numeric() ? v.baseline ?? 0 : null, lowerIsBetter: this.numeric() && v.lowerIsBetter, active: this.i ? v.active : undefined };
    (this.i ? this.api.updateIndicator(this.data.objectiveId, this.i.id, body) : this.api.addIndicator(this.data.objectiveId, body)).subscribe({
      next: d => this.ref.close(d), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}

/** Record a measurement, or correct an earlier one (the earlier reading stays in the history). */
@Component({
  selector: 'app-measurement-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.correcting ? 'Correct measurement' : 'Record measurement' }}: {{ data.indicator.name }}</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content class="!pt-2">
        <div class="space-y-4">
          @if (data.correcting) { <p class="rounded-lg bg-warning/10 p-3 text-sm text-warning">This replaces the reading from {{ data.correcting.measuredOn }}; the original stays visible in the history.</p> }
          @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
          <div class="field"><label for="m-date">Measured on</label>
            <input id="m-date" type="date" formControlName="measuredOn" class="input" [max]="today" [class.invalid]="form.controls.measuredOn.invalid && form.controls.measuredOn.touched" />
            @if (form.controls.measuredOn.invalid && form.controls.measuredOn.touched) { <p class="field-error">Choose a date that is not in the future.</p> }</div>
          @if (data.indicator.type === 'QUALITATIVE') {
            <div class="field"><label for="m-rating">Rating</label>
              <select id="m-rating" formControlName="rating" class="input" [class.invalid]="form.controls.rating.invalid && form.controls.rating.touched">
                <option value="">Select…</option>@for (r of ratings; track r[0]) { <option [value]="r[0]">{{ r[1] }}</option> }</select>
              @if (form.controls.rating.invalid && form.controls.rating.touched) { <p class="field-error">Choose a rating.</p> }</div>
          } @else {
            <div class="field"><label for="m-val">Value{{ data.indicator.unit ? ' (' + data.indicator.unit + ')' : '' }}</label>
              <input id="m-val" type="number" step="any" min="0" formControlName="value" class="input" [class.invalid]="form.controls.value.invalid && form.controls.value.touched" />
              @if (form.controls.value.invalid && form.controls.value.touched) { <p class="field-error">Enter a value of 0 or more.</p> }</div>
          }
          <div class="field"><label for="m-notes">Notes</label><textarea id="m-notes" rows="2" formControlName="notes" class="input"></textarea></div>
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save' }}</button>
      </mat-dialog-actions>
    </form>`,
})
export class MeasurementDialog {
  protected readonly data = inject<{ objectiveId: string; indicator: Indicator; correcting?: Measurement }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<MeasurementDialog, ObjectiveDetail>);
  private readonly api = inject(ObjectivesApi);
  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly ratings = Object.entries(RATING_LABEL);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    measuredOn: [this.data.correcting?.measuredOn ?? this.today, [Validators.required, (c: AbstractControl) => (c.value > this.today ? { future: true } : null)]],
    value: [this.data.correcting?.value ?? null as number | null],
    rating: [this.data.correcting?.rating ?? '' as Rating | ''],
    notes: [''],
  });

  constructor() {
    const q = this.data.indicator.type === 'QUALITATIVE';
    this.form.controls.value.setValidators(q ? [] : [Validators.required, Validators.min(0)]);
    this.form.controls.rating.setValidators(q ? [Validators.required] : []);
  }

  protected save(): void {
    this.form.markAllAsTouched();
    this.form.controls.value.updateValueAndValidity();
    this.form.controls.rating.updateValueAndValidity();
    if (this.form.invalid || this.saving()) return;
    this.saving.set(true);
    const v = this.form.getRawValue();
    const q = this.data.indicator.type === 'QUALITATIVE';
    const body: MeasurementForm = { measuredOn: v.measuredOn, value: q ? null : v.value, rating: q ? (v.rating as Rating) : null, notes: v.notes.trim() || null,
      supersedesId: this.data.correcting?.id ?? null };
    this.api.measure(this.data.objectiveId, this.data.indicator.id, body).subscribe({
      next: d => this.ref.close(d), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}
