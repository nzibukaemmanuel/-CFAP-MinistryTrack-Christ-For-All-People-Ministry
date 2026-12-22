import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { debounceTime, distinctUntilChanged, startWith, switchMap } from 'rxjs';
import { errorMessage } from '../../shared/util/errors';
import { Candidate, Category, MemberRole, MinistriesApi, Ministry, PersonRef } from './ministries.api';

interface FormData {
  categories: Category[];
  ministry?: Ministry;
  /** Ministry leaders may only change description and purpose. */
  profileOnly?: boolean;
  canPickLeader?: boolean;
}

/** Create / edit a ministry. */
@Component({
  selector: 'app-ministry-form-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.ministry ? 'Edit department' : 'New department' }}</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content class="!pt-2">
        <div class="space-y-4">
          @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
          <div class="field">
            <label for="m-name">Name</label>
            <input id="m-name" formControlName="name" class="input" [readonly]="data.profileOnly"
                   [class.invalid]="form.controls.name.invalid && form.controls.name.touched" />
            @if (form.controls.name.invalid && form.controls.name.touched) { <p class="field-error">Name is required (max 150 characters).</p> }
          </div>
          @if (!data.profileOnly) {
            <div class="grid gap-4 sm:grid-cols-2">
              <div class="field">
                <label for="m-cat">Category</label>
                <select id="m-cat" formControlName="categoryId" class="input">
                  <option value="">None</option>
                  @for (c of data.categories; track c.id) {
                    @if (c.active || c.id === form.controls.categoryId.value) { <option [value]="c.id">{{ c.name }}</option> }
                  }
                </select>
              </div>
              <div class="field">
                <label for="m-est">Established</label>
                <input id="m-est" type="date" formControlName="establishedOn" class="input" [max]="today" />
                @if (form.controls.establishedOn.invalid) { <p class="field-error">Date cannot be in the future.</p> }
              </div>
            </div>
          }
          <div class="field">
            <label for="m-desc">Description</label>
            <textarea id="m-desc" formControlName="description" rows="3" class="input"></textarea>
          </div>
          <div class="field">
            <label for="m-purpose">Purpose</label>
            <textarea id="m-purpose" formControlName="purpose" rows="3" class="input"></textarea>
          </div>
          @if (data.canPickLeader && !data.ministry) {
            <div class="field">
              <label for="m-leader">Leader (optional)</label>
              <select id="m-leader" formControlName="leaderId" class="input">
                <option value="">Assign later</option>
                @for (p of leaders(); track p.id) { <option [value]="p.id">{{ p.name }}</option> }
              </select>
              @if (leaders().length === 0) { <p class="mt-1 text-xs text-muted">No users with the Department Leader role yet.</p> }
            </div>
          }
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save' }}</button>
      </mat-dialog-actions>
    </form>`,
})
export class MinistryFormDialog {
  protected readonly data = inject<FormData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<MinistryFormDialog, Ministry>);
  private readonly api = inject(MinistriesApi);
  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly leaders = signal<PersonRef[]>([]);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    name: [this.data.ministry?.name ?? '', [Validators.required, Validators.maxLength(150)]],
    categoryId: [this.data.ministry?.categoryId ?? ''],
    establishedOn: [this.data.ministry?.establishedOn ?? '', (c: { value: string }) => (c.value && c.value > this.today ? { future: true } : null)],
    description: [this.data.ministry?.description ?? '', Validators.maxLength(2000)],
    purpose: [this.data.ministry?.purpose ?? '', Validators.maxLength(2000)],
    leaderId: [''],
  });

  constructor() {
    if (this.data.canPickLeader && !this.data.ministry) {
      this.api.leaderCandidates('').subscribe({ next: l => this.leaders.set(l), error: () => this.leaders.set([]) });
    }
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) return;
    this.saving.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    const base = {
      name: v.name.trim(), description: v.description.trim() || null, purpose: v.purpose.trim() || null,
      categoryId: v.categoryId || null, establishedOn: v.establishedOn || null,
    };
    const failed = (e: unknown) => { this.error.set(errorMessage(e)); this.saving.set(false); };
    const done = (m: Ministry) => this.ref.close(m);
    if (!this.data.ministry) this.api.create({ ...base, leaderId: v.leaderId || null }).subscribe({ next: done, error: failed });
    else if (this.data.profileOnly) {
      this.api.updateProfile(this.data.ministry.id, { description: base.description, purpose: base.purpose }).subscribe({ next: done, error: failed });
    } else this.api.update(this.data.ministry.id, base).subscribe({ next: done, error: failed });
  }
}

/** Pick (or clear) the ministry leader. Only users holding the Ministry Leader role are offered. */
@Component({
  selector: 'app-assign-leader-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Assign leader</h2>
    <mat-dialog-content>
      @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
      <div class="field">
        <label for="l-search">Find a Department Leader</label>
        <input id="l-search" type="search" class="input" [formControl]="search" placeholder="Name or email" />
      </div>
      <ul class="mt-3 max-h-64 divide-y divide-line overflow-y-auto rounded-lg border border-line text-sm" aria-label="Department leaders">
        @for (p of people(); track p.id) {
          <li>
            <button type="button" class="flex w-full items-center justify-between px-3 py-2 text-left hover:bg-brand/5" [disabled]="saving()" (click)="pick(p.id)">
              {{ p.name }}
              @if (p.id === data.ministry.leader?.id) { <span class="badge bg-brand/10 text-brand dark:text-white">Current</span> }
            </button>
          </li>
        } @empty { <li class="p-3 text-muted">No matching users with the Department Leader role.</li> }
      </ul>
    </mat-dialog-content>
    <mat-dialog-actions align="end" class="gap-2">
      @if (data.ministry.leader) { <button type="button" class="btn-ghost" (click)="pick(null)" [disabled]="saving()">Remove leader</button> }
      <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
    </mat-dialog-actions>`,
})
export class AssignLeaderDialog {
  protected readonly data = inject<{ ministry: Ministry }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<AssignLeaderDialog, Ministry>);
  private readonly api = inject(MinistriesApi);
  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly people = signal<PersonRef[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.search.valueChanges.pipe(startWith(''), debounceTime(250), distinctUntilChanged(),
      switchMap(q => this.api.leaderCandidates(q)), takeUntilDestroyed())
      .subscribe({ next: p => this.people.set(p), error: e => this.error.set(errorMessage(e)) });
  }

  protected pick(id: string | null): void {
    this.saving.set(true);
    this.api.setLeader(this.data.ministry.id, id).subscribe({
      next: m => this.ref.close(m),
      error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}

/** Search users who are not yet members and add one with a role. */
@Component({
  selector: 'app-add-member-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Add member</h2>
    <mat-dialog-content>
      @if (error()) { <div role="alert" class="mb-3 rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
      <div class="grid gap-3 sm:grid-cols-3">
        <div class="field sm:col-span-2">
          <label for="a-search">Find a person</label>
          <input id="a-search" type="search" class="input" [formControl]="search" placeholder="Name or email" />
        </div>
        <div class="field">
          <label for="a-role">Role</label>
          <select id="a-role" class="input" [formControl]="role"><option value="MEMBER">Member</option><option value="COORDINATOR">Coordinator</option></select>
        </div>
      </div>
      <ul class="mt-3 max-h-64 divide-y divide-line overflow-y-auto rounded-lg border border-line text-sm">
        @for (c of people(); track c.id) {
          <li>
            <button type="button" class="flex w-full flex-col px-3 py-2 text-left hover:bg-brand/5" [disabled]="saving()" (click)="add(c)">
              <span class="font-medium">{{ c.name }}</span><span class="text-xs text-muted">{{ c.email }}</span>
            </button>
          </li>
        } @empty { <li class="p-3 text-muted">No available people match.</li> }
      </ul>
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button type="button" class="btn-ghost" mat-dialog-close>Close</button></mat-dialog-actions>`,
})
export class AddMemberDialog {
  protected readonly data = inject<{ ministryId: string }>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<AddMemberDialog, boolean>);
  private readonly api = inject(MinistriesApi);
  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly role = new FormControl<MemberRole>('MEMBER', { nonNullable: true });
  protected readonly people = signal<Candidate[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.search.valueChanges.pipe(startWith(''), debounceTime(250), distinctUntilChanged(),
      switchMap(q => this.api.memberCandidates(this.data.ministryId, q)), takeUntilDestroyed())
      .subscribe({ next: p => this.people.set(p), error: e => this.error.set(errorMessage(e)) });
  }

  protected add(c: Candidate): void {
    this.saving.set(true);
    this.error.set(null);
    this.api.addMember(this.data.ministryId, c.id, this.role.value).subscribe({
      next: () => this.ref.close(true),
      error: e => { this.error.set(errorMessage(e)); this.saving.set(false); },
    });
  }
}
