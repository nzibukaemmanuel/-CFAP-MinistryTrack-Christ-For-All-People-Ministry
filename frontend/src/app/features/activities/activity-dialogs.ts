import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { errorMessage } from '../../shared/util/errors';
import { Member, MinistriesApi, Ministry } from '../ministries/ministries.api';
import { ObjectiveSummary, ObjectivesApi } from '../objectives/objectives.api';
import { ActivitiesApi, ActivityCategory, ActivityDetail, ActivityForm, AssignmentRole } from './activities.api';

/** ISO instant -> value for <input type="datetime-local"> in the user's time zone. */
export function toLocalInput(iso: string): string {
  const d = new Date(iso);
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
}

/** Plan or edit an activity (drafts only). */
@Component({
  selector: 'app-activity-form-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.activity ? 'Edit activity' : 'Plan an activity' }}</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content class="!pt-2">
        <div class="space-y-4">
          @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
          <div class="field">
            <label for="a-title">Title</label>
            <input id="a-title" formControlName="title" class="input" [class.invalid]="invalid('title')" />
            @if (invalid('title')) { <p class="field-error">A title is required (max 200 characters).</p> }
          </div>
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field">
              <label for="a-min">Department</label>
              <select id="a-min" formControlName="ministryId" class="input" [class.invalid]="invalid('ministryId')">
                <option value="">Select…</option>
                @for (m of data.ministries; track m.id) { <option [value]="m.id">{{ m.name }}</option> }
              </select>
              @if (invalid('ministryId')) { <p class="field-error">Choose a department.</p> }
            </div>
            <div class="field">
              <label for="a-cat">Category</label>
              <select id="a-cat" formControlName="categoryId" class="input" [class.invalid]="invalid('categoryId')">
                <option value="">Select…</option>
                @for (c of data.categories; track c.id) { @if (c.active) { <option [value]="c.id">{{ c.name }}</option> } }
              </select>
              @if (invalid('categoryId')) { <p class="field-error">Choose a category.</p> }
            </div>
            <div class="field">
              <label for="a-start">Starts</label>
              <input id="a-start" type="datetime-local" formControlName="startAt" class="input" [class.invalid]="invalid('startAt')" />
              @if (invalid('startAt')) { <p class="field-error">A start date and time is required.</p> }
            </div>
            <div class="field">
              <label for="a-end">Ends</label>
              <input id="a-end" type="datetime-local" formControlName="endAt" class="input" [class.invalid]="invalid('endAt') || form.errors?.['order']" />
              @if (invalid('endAt')) { <p class="field-error">An end date and time is required.</p> }
              @else if (form.errors?.['order'] && form.controls.endAt.touched) { <p class="field-error">The end must not be before the start.</p> }
            </div>
            <div class="field"><label for="a-loc">Location</label><input id="a-loc" formControlName="location" class="input" /></div>
            <div class="field">
              <label for="a-pri">Priority</label>
              <select id="a-pri" formControlName="priority" class="input"><option value="LOW">Low</option><option value="MEDIUM">Medium</option><option value="HIGH">High</option><option value="CRITICAL">Critical</option></select>
            </div>
            <div class="field">
              <label for="a-lvl">Plan level</label>
              <select id="a-lvl" formControlName="planLevel" class="input"><option value="MONTHLY">Monthly</option><option value="QUARTERLY">Quarterly</option><option value="ANNUAL">Annual</option></select>
            </div>
            <div class="field">
              <label for="a-att">Expected attendance</label>
              <input id="a-att" type="number" min="0" formControlName="expectedAttendance" class="input" [class.invalid]="invalid('expectedAttendance')" />
            </div>
            <div class="field">
              <label for="a-bud">Estimated budget</label>
              <input id="a-bud" type="number" min="0" step="0.01" formControlName="estimatedBudget" class="input" [class.invalid]="invalid('estimatedBudget')" />
              @if (invalid('estimatedBudget')) { <p class="field-error">Enter an amount of 0 or more.</p> }
            </div>
            <div class="field"><label for="a-aud">Target audience</label><input id="a-aud" formControlName="targetAudience" class="input" /></div>
          </div>
          <div class="field"><label for="a-desc">Description</label><textarea id="a-desc" formControlName="description" rows="3" class="input"></textarea></div>
          <div class="field"><label for="a-out">Expected outcomes</label><textarea id="a-out" formControlName="expectedOutcomes" rows="2" class="input"></textarea></div>
          <div class="field"><label for="a-res">Required resources</label><textarea id="a-res" formControlName="requiredResources" rows="2" class="input"></textarea></div>
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save draft' }}</button>
      </mat-dialog-actions>
    </form>`,
})
export class ActivityFormDialog {
  protected readonly data = inject<{ ministries: Ministry[]; categories: ActivityCategory[]; activity?: ActivityDetail }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<ActivityFormDialog, ActivityDetail>);
  private readonly api = inject(ActivitiesApi);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly a = this.data.activity;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    title: [this.a?.summary.title ?? '', [Validators.required, Validators.maxLength(200)]],
    ministryId: [this.a?.summary.ministryId ?? (this.data.ministries.length === 1 ? this.data.ministries[0].id : ''), Validators.required],
    categoryId: [this.a?.categoryId ?? '', Validators.required],
    startAt: [this.a ? toLocalInput(this.a.summary.startAt) : '', Validators.required],
    endAt: [this.a ? toLocalInput(this.a.summary.endAt) : '', Validators.required],
    location: [this.a?.summary.location ?? ''],
    priority: [this.a?.summary.priority ?? 'MEDIUM'],
    planLevel: [this.a?.planLevel ?? 'MONTHLY'],
    expectedAttendance: [this.a?.expectedAttendance ?? (null as number | null), [Validators.min(0)]],
    estimatedBudget: [this.a?.estimatedBudget ?? 0, [Validators.required, Validators.min(0)]],
    targetAudience: [this.a?.targetAudience ?? ''],
    description: [this.a?.description ?? ''],
    expectedOutcomes: [this.a?.expectedOutcomes ?? ''],
    requiredResources: [this.a?.requiredResources ?? ''],
  }, { validators: g => {
    const s = g.get('startAt')?.value, e = g.get('endAt')?.value;
    return s && e && new Date(e) < new Date(s) ? { order: true } : null;
  } });

  protected invalid(c: keyof typeof this.form.controls): boolean { const x = this.form.controls[c]; return x.invalid && x.touched; }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) return;
    this.saving.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    const body: ActivityForm = {
      ministryId: v.ministryId, categoryId: v.categoryId, title: v.title.trim(),
      description: v.description.trim() || null, expectedOutcomes: v.expectedOutcomes.trim() || null,
      targetAudience: v.targetAudience.trim() || null, planLevel: v.planLevel, startAt: new Date(v.startAt).toISOString(),
      endAt: new Date(v.endAt).toISOString(), location: v.location.trim() || null, expectedAttendance: v.expectedAttendance,
      estimatedBudget: v.estimatedBudget ?? 0, requiredResources: v.requiredResources.trim() || null, priority: v.priority,
    };
    const call = this.a ? this.api.update(this.a.summary.id, body) : this.api.create(body);
    call.subscribe({ next: d => this.ref.close(d), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); } });
  }
}

export interface TextPromptData {
  title: string; label: string; required: boolean; confirmLabel: string; danger?: boolean;
  hint?: string; percent?: { min: number }; options?: { value: string; label: string }[]; optionLabel?: string;
}
export interface TextPromptResult { text: string; option?: string; percent?: number; }

/** Collects a reason, comment or note (optionally with a choice and a percentage) before a workflow step. */
@Component({
  selector: 'app-text-prompt-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <form (submit)="$event.preventDefault(); submit()" novalidate>
      <mat-dialog-content>
        @if (data.hint) { <p class="mb-3 text-sm text-muted">{{ data.hint }}</p> }
        <div class="space-y-4">
          @if (data.options) {
            <div class="field"><label for="p-opt">{{ data.optionLabel }}</label>
              <select id="p-opt" class="input" [formControl]="option">@for (o of data.options; track o.value) { <option [value]="o.value">{{ o.label }}</option> }</select></div>
          }
          @if (data.percent) {
            <div class="field"><label for="p-pct">Progress (%)</label>
              <input id="p-pct" type="number" class="input" [min]="data.percent.min" max="99" [formControl]="percent" [class.invalid]="percent.invalid && tried()" />
              @if (percent.invalid && tried()) { <p class="field-error">Enter a number from {{ data.percent.min }} to 99.</p> }</div>
          }
          <div class="field"><label for="p-text">{{ data.label }}</label>
            <textarea id="p-text" rows="4" class="input" [formControl]="text" [class.invalid]="text.invalid && tried()"></textarea>
            @if (text.invalid && tried()) { <p class="field-error">This is required.</p> }</div>
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" [class]="data.danger ? 'btn-danger' : 'btn-primary'">{{ data.confirmLabel }}</button>
      </mat-dialog-actions>
    </form>`,
})
export class TextPromptDialog {
  protected readonly data = inject<TextPromptData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<TextPromptDialog, TextPromptResult>);
  protected readonly tried = signal(false);
  protected readonly text = new FormControl('', { nonNullable: true, validators: this.data.required ? [Validators.required, Validators.pattern(/\S/)] : [] });
  protected readonly option = new FormControl(this.data.options?.[0]?.value ?? '', { nonNullable: true });
  protected readonly percent = new FormControl<number | null>(this.data.percent?.min ?? null,
    this.data.percent ? [Validators.required, Validators.min(this.data.percent.min), Validators.max(99)] : []);

  protected submit(): void {
    this.tried.set(true);
    if (this.text.invalid || this.percent.invalid) return;
    this.ref.close({ text: this.text.value.trim(), option: this.data.options ? this.option.value : undefined, percent: this.percent.value ?? undefined });
  }
}

/** Assign an active ministry member to the activity. */
@Component({
  selector: 'app-assign-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Assign a person</h2>
    <form (submit)="$event.preventDefault(); save()" novalidate>
      <mat-dialog-content>
        @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="space-y-4">
          <div class="field"><label for="s-user">Member</label>
            <select id="s-user" class="input" [formControl]="user" [class.invalid]="user.invalid && tried()">
              <option value="">Select…</option>@for (m of members(); track m.userId) { <option [value]="m.userId">{{ m.name }}</option> }</select>
            @if (user.invalid && tried()) { <p class="field-error">Choose a member.</p> }</div>
          <div class="field"><label for="s-role">Role</label>
            <select id="s-role" class="input" [formControl]="role"><option value="COORDINATOR">Coordinator</option><option value="VOLUNTEER">Volunteer</option><option value="PARTICIPANT">Participant</option></select></div>
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">Assign</button>
      </mat-dialog-actions>
    </form>`,
})
export class AssignDialog {
  protected readonly data = inject<{ activityId: string; ministryId: string }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<AssignDialog, ActivityDetail>);
  private readonly api = inject(ActivitiesApi);
  protected readonly members = signal<Member[]>([]);
  protected readonly saving = signal(false);
  protected readonly tried = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly user = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  protected readonly role = new FormControl<AssignmentRole>('VOLUNTEER', { nonNullable: true });

  constructor() {
    inject(MinistriesApi).members(this.data.ministryId, false).subscribe({ next: p => this.members.set(p.items), error: e => this.error.set(errorMessage(e)) });
  }

  protected save(): void {
    this.tried.set(true);
    if (this.user.invalid || this.saving()) return;
    this.saving.set(true);
    this.api.assign(this.data.activityId, this.user.value, this.role.value).subscribe({
      next: d => this.ref.close(d), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}

/** Add a task to the activity. */
@Component({
  selector: 'app-task-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Add task</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content>
        @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="space-y-4">
          <div class="field"><label for="t-title">Task</label><input id="t-title" formControlName="title" class="input" [class.invalid]="form.controls.title.invalid && form.controls.title.touched" />
            @if (form.controls.title.invalid && form.controls.title.touched) { <p class="field-error">A task title is required.</p> }</div>
          <div class="field"><label for="t-desc">Details</label><textarea id="t-desc" rows="2" formControlName="description" class="input"></textarea></div>
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field"><label for="t-who">Assignee</label>
              <select id="t-who" formControlName="assigneeId" class="input"><option value="">Unassigned</option>@for (m of members(); track m.userId) { <option [value]="m.userId">{{ m.name }}</option> }</select></div>
            <div class="field"><label for="t-due">Due date</label><input id="t-due" type="date" formControlName="dueDate" class="input" /></div>
          </div>
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">Add task</button>
      </mat-dialog-actions>
    </form>`,
})
export class TaskDialog {
  protected readonly data = inject<{ activityId: string; ministryId: string }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<TaskDialog, ActivityDetail>);
  private readonly api = inject(ActivitiesApi);
  protected readonly members = signal<Member[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    title: ['', [Validators.required, Validators.maxLength(200), Validators.pattern(/\S/)]], description: [''], assigneeId: [''], dueDate: [''],
  });

  constructor() {
    inject(MinistriesApi).members(this.data.ministryId, false).subscribe({ next: p => this.members.set(p.items), error: e => this.error.set(errorMessage(e)) });
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) return;
    this.saving.set(true);
    const v = this.form.getRawValue();
    this.api.addTask(this.data.activityId, { title: v.title.trim(), description: v.description.trim() || null, assigneeId: v.assigneeId || null, dueDate: v.dueDate || null }).subscribe({
      next: d => this.ref.close(d), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}

/** Choose which active objectives (church-wide, or this ministry's own) the activity contributes to. */
@Component({
  selector: 'app-link-objectives-dialog',
  imports: [MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Linked objectives</h2>
    <mat-dialog-content>
      @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
      @if (loading()) { <div class="skeleton h-24"></div> }
      @else if (options().length === 0) { <p class="text-sm text-muted">There are no active objectives to link yet.</p> }
      @else {
        <ul class="max-h-72 divide-y divide-line overflow-y-auto rounded-lg border border-line text-sm" role="group" aria-label="Objectives">
          @for (o of options(); track o.id) {
            <li><label class="flex cursor-pointer items-start gap-3 p-3 hover:bg-brand/5">
              <input type="checkbox" class="mt-1" [checked]="selected().has(o.id)" (change)="toggle(o.id)" />
              <span>{{ o.title }}<span class="block text-xs text-muted">{{ o.scope === 'CHURCH' ? 'Church-wide' : o.ministryName }}</span></span></label></li>
          }
        </ul>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end" class="gap-2">
      <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
      <button type="button" class="btn-primary" [disabled]="saving() || loading()" (click)="save()">{{ saving() ? 'Saving…' : 'Save' }}</button>
    </mat-dialog-actions>`,
})
export class LinkObjectivesDialog {
  protected readonly data = inject<{ activityId: string; ministryId: string; current: string[] }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<LinkObjectivesDialog, ActivityDetail>);
  private readonly api = inject(ActivitiesApi);
  protected readonly options = signal<ObjectiveSummary[]>([]);
  protected readonly selected = signal(new Set<string>(this.data.current));
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    const objectives = inject(ObjectivesApi);
    forkJoin([objectives.list({ scope: 'CHURCH', status: 'ACTIVE', page: 0, size: 100 }), objectives.list({ scope: 'MINISTRY', ministryId: this.data.ministryId, status: 'ACTIVE', page: 0, size: 100 })])
      .subscribe({ next: ([c, m]) => { this.options.set([...c.items, ...m.items]); this.loading.set(false); }, error: e => { this.error.set(errorMessage(e)); this.loading.set(false); } });
  }

  protected toggle(id: string): void {
    this.selected.update(s => { const n = new Set(s); if (n.has(id)) n.delete(id); else n.add(id); return n; });
  }

  protected save(): void {
    this.saving.set(true);
    this.api.setObjectives(this.data.activityId, [...this.selected()]).subscribe({
      next: d => this.ref.close(d), error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}
