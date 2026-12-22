import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { PasswordToggle } from '../../shared/components/password-toggle';
import { PASSWORD_HINT, matchesControl, passwordPolicy } from '../../shared/util/validators';

@Component({
  selector: 'app-reset-password',
  imports: [ReactiveFormsModule, RouterLink, PasswordToggle],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 class="mb-4 text-lg font-semibold">Choose a new password</h2>
    @if (!token()) {
      <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">This reset link is incomplete. Request a new one.</div>
      <p class="mt-4 text-center text-sm"><a routerLink="/forgot-password" class="text-brand underline dark:text-white">Request a reset link</a></p>
    } @else {
      <form [formGroup]="form" (ngSubmit)="submit()" novalidate class="space-y-4">
        @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="field">
          <label for="np">New password</label>
          <input id="np" type="password" appPasswordToggle formControlName="newPassword" autocomplete="new-password" class="input"
                 [class.invalid]="form.controls.newPassword.invalid && form.controls.newPassword.touched" />
          <p class="mt-1 text-xs text-muted">{{ hint }}</p>
          @if (form.controls.newPassword.invalid && form.controls.newPassword.touched) { <p class="field-error">Password does not meet the requirements.</p> }
        </div>
        <div class="field">
          <label for="cp">Confirm password</label>
          <input id="cp" type="password" appPasswordToggle formControlName="confirm" autocomplete="new-password" class="input"
                 [class.invalid]="form.controls.confirm.invalid && form.controls.confirm.touched" />
          @if (form.controls.confirm.hasError('mismatch') && form.controls.confirm.touched) { <p class="field-error">Passwords do not match.</p> }
        </div>
        <button type="submit" class="btn-primary w-full" [disabled]="loading()">Update password</button>
      </form>
    }`,
})
export class ResetPassword {
  /** Bound from the ?token= query parameter (withComponentInputBinding). */
  readonly token = input<string>();

  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  protected readonly hint = PASSWORD_HINT;
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    newPassword: ['', [Validators.required, passwordPolicy]],
    confirm: ['', [Validators.required, matchesControl('newPassword')]],
  });

  constructor() {
    // Re-check the confirmation whenever the new password changes.
    this.form.controls.newPassword.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.form.controls.confirm.updateValueAndValidity());
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.loading() || !this.token()) return;
    this.loading.set(true);
    this.auth.resetPassword(this.token()!, this.form.getRawValue().newPassword).subscribe({
      next: m => { this.toast.success(m); void this.router.navigate(['/login']); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }
}
