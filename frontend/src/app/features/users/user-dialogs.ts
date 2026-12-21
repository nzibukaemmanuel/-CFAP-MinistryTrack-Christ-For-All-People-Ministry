import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { forkJoin, of, switchMap } from 'rxjs';
import { Role, User } from '../../core/auth/auth.models';
import { AuthService } from '../../core/auth/auth.service';
import { errorMessage } from '../../shared/util/errors';
import { UsersApi } from './users.api';

interface DialogData { roles: Role[]; user?: User; }

/** Create (no `user`) or edit (with `user`) a user account. */
@Component({
  selector: 'app-user-form-dialog',
  imports: [ReactiveFormsModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.user ? 'Edit user' : 'New user' }}</h2>
    <form [formGroup]="form" (ngSubmit)="save()" novalidate>
      <mat-dialog-content class="!pt-2">
        <div class="space-y-4">
          @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
          <div class="field">
            <label for="u-email">Email</label>
            <input id="u-email" type="email" formControlName="email" class="input" [readonly]="!!data.user"
                   [class.invalid]="show('email')" />
            @if (show('email')) { <p class="field-error">Enter a valid email address.</p> }
          </div>
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field">
              <label for="u-first">First name</label>
              <input id="u-first" formControlName="firstName" class="input" [class.invalid]="show('firstName')" />
              @if (show('firstName')) { <p class="field-error">Required.</p> }
            </div>
            <div class="field">
              <label for="u-last">Last name</label>
              <input id="u-last" formControlName="lastName" class="input" [class.invalid]="show('lastName')" />
              @if (show('lastName')) { <p class="field-error">Required.</p> }
            </div>
          </div>
          <div class="field">
            <label for="u-phone">Phone (optional)</label>
            <input id="u-phone" formControlName="phone" class="input" autocomplete="off" />
          </div>
          @if (canAssignRoles) {
            <fieldset class="field">
              <legend class="mb-1 text-[0.8125rem] font-semibold">Roles</legend>
              <div class="space-y-2">
                @for (r of data.roles; track r.code) {
                  <label class="flex cursor-pointer items-start gap-2 text-sm">
                    <input type="checkbox" class="mt-1" [checked]="selected().has(r.code)" (change)="toggle(r.code)" />
                    <span><span class="font-medium">{{ r.name }}</span><br /><span class="text-xs text-muted">{{ r.description }}</span></span>
                  </label>
                }
              </div>
              @if (rolesTouched() && selected().size === 0) { <p class="field-error">Select at least one role.</p> }
            </fieldset>
          }
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end" class="gap-2">
        <button type="button" class="btn-ghost" mat-dialog-close>Cancel</button>
        <button type="submit" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save' }}</button>
      </mat-dialog-actions>
    </form>`,
})
export class UserFormDialog {
  protected readonly data = inject<DialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<UserFormDialog, User | { created: User; temporaryPassword: string }>);
  private readonly api = inject(UsersApi);
  protected readonly canAssignRoles = inject(AuthService).hasPermission('ROLE_MANAGE');

  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly rolesTouched = signal(false);
  protected readonly selected = signal(new Set<string>(this.data.user?.roles ?? []));
  protected readonly form = inject(FormBuilder).nonNullable.group({
    email: [this.data.user?.email ?? '', [Validators.required, Validators.email]],
    firstName: [this.data.user?.firstName ?? '', [Validators.required, Validators.maxLength(100)]],
    lastName: [this.data.user?.lastName ?? '', [Validators.required, Validators.maxLength(100)]],
    phone: [this.data.user?.phone ?? ''],
  });

  protected show(name: 'email' | 'firstName' | 'lastName'): boolean {
    const c = this.form.controls[name];
    return c.invalid && (c.touched || c.dirty);
  }

  protected toggle(code: string): void {
    this.rolesTouched.set(true);
    this.selected.update(s => { const n = new Set(s); n.has(code) ? n.delete(code) : n.add(code); return n; });
  }

  protected save(): void {
    this.form.markAllAsTouched();
    this.rolesTouched.set(true);
    if (this.form.invalid || this.selected().size === 0 || this.saving()) return;
    this.saving.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    const phone = v.phone.trim() || null;
    const roles = [...this.selected()];
    const failed = (e: unknown) => { this.error.set(errorMessage(e)); this.saving.set(false); };

    if (!this.data.user) {
      this.api.create({ email: v.email, firstName: v.firstName, lastName: v.lastName, phone, roles }).subscribe({
        next: c => this.ref.close({ created: c.user, temporaryPassword: c.temporaryPassword }), error: failed });
      return;
    }
    const u = this.data.user;
    const rolesChanged = this.canAssignRoles && roles.slice().sort().join() !== u.roles.slice().sort().join();
    this.api.update(u.id, { firstName: v.firstName, lastName: v.lastName, phone }).pipe(
      switchMap(updated => rolesChanged ? this.api.setRoles(u.id, roles) : of(updated))).subscribe({
        next: saved => this.ref.close(saved), error: failed });
  }
}

/** Shows a one-time temporary password after account creation. */
@Component({
  selector: 'app-temp-password-dialog',
  imports: [MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>User created</h2>
    <mat-dialog-content>
      <p class="text-sm">Give this temporary password to <strong>{{ data.email }}</strong> through a secure channel.
        It is shown only once and must be changed at first sign-in.</p>
      <div class="mt-4 flex items-center gap-2">
        <code class="flex-1 select-all rounded-lg border border-line bg-canvas px-3 py-2 font-mono text-base">{{ data.password }}</code>
        <button type="button" class="btn-ghost" (click)="copy()">{{ copied() ? 'Copied' : 'Copy' }}</button>
      </div>
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button type="button" class="btn-primary" mat-dialog-close cdkFocusInitial>Done</button></mat-dialog-actions>`,
})
export class TempPasswordDialog {
  protected readonly data = inject<{ email: string; password: string }>(MAT_DIALOG_DATA);
  protected readonly copied = signal(false);

  protected copy(): void {
    void navigator.clipboard?.writeText(this.data.password).then(() => this.copied.set(true));
  }
}
