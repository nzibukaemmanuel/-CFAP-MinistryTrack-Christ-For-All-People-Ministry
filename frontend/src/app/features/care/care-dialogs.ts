import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { errorMessage } from '../../shared/util/errors';
import { CareApi, CareItem, CareKind, CareOwner, KIND_LABEL } from './care.api';

const today = (): string => new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 10);

/** Create or change a care item: who it is about, what is needed, who owns it and by when. */
@Component({
  selector: 'app-care-form-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.item ? 'Edit care item' : 'New care item' }}</h2>
    <mat-dialog-content class="!pt-2">
      <form id="care-form" [formGroup]="form" (ngSubmit)="save()" novalidate class="space-y-4">
        @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="grid gap-4 sm:grid-cols-2">
          <div class="field"><label for="ci-kind">Type</label><select id="ci-kind" class="input" formControlName="kind">@for (k of kinds; track k[0]) { <option [value]="k[0]">{{ k[1] }}</option> }</select></div>
          <div class="field"><label for="ci-due">Due date</label><input id="ci-due" type="date" class="input" formControlName="dueOn" [class.invalid]="bad('dueOn')" />
            @if (bad('dueOn')) { <p class="field-error">Choose a due date.</p> }</div>
        </div>
        <div class="grid gap-4 sm:grid-cols-2">
          <div class="field"><label for="ci-name">Person</label><input id="ci-name" class="input" formControlName="personName" maxlength="120" [class.invalid]="bad('personName')" />
            @if (bad('personName')) { <p class="field-error">Enter the person's name.</p> }</div>
          <div class="field"><label for="ci-contact">Contact (optional)</label><input id="ci-contact" class="input" formControlName="contact" maxlength="160" /></div>
        </div>
        <div class="field"><label for="ci-sum">What is needed</label><textarea id="ci-sum" class="input min-h-24" formControlName="summary" maxlength="1000" [class.invalid]="bad('summary')"></textarea>
          @if (bad('summary')) { <p class="field-error">Describe what is needed.</p> }</div>
        <div class="field"><label for="ci-owner">Owner</label>
          <select id="ci-owner" class="input" formControlName="ownerId"><option value="">Choose the owner</option>@for (o of data.owners; track o.id) { <option [value]="o.id">{{ o.name }}</option> }</select>
          @if (bad('ownerId')) { <p class="field-error">Choose who is responsible.</p> }</div>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end" class="gap-2">
      <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
      <button type="submit" form="care-form" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save' }}</button>
    </mat-dialog-actions>`,
})
export class CareFormDialog {
  protected readonly data = inject<{ item?: CareItem; owners: CareOwner[] }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<CareFormDialog, boolean>);
  private readonly api = inject(CareApi);
  protected readonly kinds = Object.entries(KIND_LABEL) as [CareKind, string][];
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    kind: [(this.data.item?.kind ?? 'VISITOR_FOLLOWUP') as CareKind],
    personName: [this.data.item?.personName ?? '', [Validators.required, Validators.maxLength(120)]],
    contact: [this.data.item?.contact ?? ''],
    summary: [this.data.item?.summary ?? '', [Validators.required, Validators.maxLength(1000)]],
    ownerId: [this.data.item?.ownerId ?? '', Validators.required],
    dueOn: [this.data.item?.dueOn ?? today(), Validators.required],
  });

  protected bad(n: keyof typeof this.form.controls): boolean { const c = this.form.controls[n]; return c.invalid && (c.touched || c.dirty); }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) return;
    this.saving.set(true); this.error.set(null);
    const v = this.form.getRawValue();
    const body = { ...v, personName: v.personName.trim(), summary: v.summary.trim(), contact: v.contact.trim() || null };
    (this.data.item ? this.api.update(this.data.item.id, body) : this.api.create(body)).subscribe({
      next: () => this.ref.close(true), error: e => { this.saving.set(false); this.error.set(errorMessage(e)); },
    });
  }
}

/** One care item with its notes. Notes can be added but never changed or removed. */
@Component({
  selector: 'app-care-detail-dialog',
  imports: [MatDialogModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ item().personName }}</h2>
    <mat-dialog-content>
      <p class="text-sm"><span class="badge bg-brand/10 text-brand dark:text-white">{{ kindLabel(item().kind) }}</span>
        <span class="ml-2">Owner: <strong>{{ item().ownerName }}</strong> · due {{ item().dueOn | date: 'mediumDate' }}</span>
        @if (item().overdue) { <span class="badge ml-2 bg-danger/15 text-danger">Overdue</span> }</p>
      @if (item().contact) { <p class="mt-1 text-sm text-muted">Contact: {{ item().contact }}</p> }
      <p class="mt-3 whitespace-pre-line">{{ item().summary }}</p>
      @if (item().outcome) { <p class="mt-3 rounded-lg bg-brand/10 p-3 text-sm"><strong>{{ item().status === 'DONE' ? 'Done' : 'Cancelled' }}:</strong> {{ item().outcome }}</p> }
      <h3 class="mt-4 font-semibold">History</h3>
      <ul class="mt-1 space-y-2 text-sm">
        @for (n of item().notes; track n.id) { <li class="rounded-lg border border-line p-2"><p class="whitespace-pre-line">{{ n.note }}</p><p class="text-xs text-muted">{{ n.author }} · {{ n.createdAt | date: 'medium' }}</p></li> }
        @empty { <li class="text-muted">No notes yet.</li> }
      </ul>
      @if (item().status === 'OPEN') {
        @if (error()) { <p role="alert" class="mt-2 text-sm text-danger">{{ error() }}</p> }
        <div class="field mt-3"><label for="cn-note">Add a note</label><textarea id="cn-note" class="input min-h-20" maxlength="1000" #t (input)="text.set(t.value)"></textarea></div>
        <button type="button" class="btn-primary mt-2" [disabled]="!text().trim() || saving()" (click)="add(t)">Add note</button>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button type="button" class="btn-ghost" mat-dialog-close>Close</button></mat-dialog-actions>`,
})
export class CareDetailDialog {
  private readonly data = inject<{ item: CareItem }>(MAT_DIALOG_DATA);
  private readonly api = inject(CareApi);
  protected readonly item = signal<CareItem>(this.data.item);
  protected readonly text = signal('');
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() { this.api.get(this.data.item.id).subscribe({ next: i => this.item.set(i), error: e => this.error.set(errorMessage(e)) }); }

  protected kindLabel(k: CareKind): string { return KIND_LABEL[k]; }

  protected add(box: HTMLTextAreaElement): void {
    this.saving.set(true); this.error.set(null);
    this.api.addNote(this.item().id, this.text().trim()).subscribe({
      next: i => { this.item.set(i); box.value = ''; this.text.set(''); this.saving.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}
