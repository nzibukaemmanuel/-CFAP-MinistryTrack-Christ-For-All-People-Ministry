import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { PasswordToggle } from '../../shared/components/password-toggle';
import { PASSWORD_HINT, matchesControl, passwordPolicy } from '../../shared/util/validators';

@Component({
  selector: 'app-change-password',
  imports: [ReactiveFormsModule, RouterLink, PasswordToggle],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mx-auto max-w-md" [class.mt-10]="forced()">
      <div class="card p-6">
        <h2 class="text-lg font-semibold">Change password</h2>
        @if (forced()) {
          <p class="mb-4 mt-1 text-sm text-muted">You are using a temporary password. Choose a new one to continue.</p>
        }
        <form [formGroup]="form" (ngSubmit)="submit()" novalidate class="mt-4 space-y-4">
          @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
          <div class="field">
            <label for="cur">Current password</label>
            <input id="cur" type="password" appPasswordToggle formControlName="currentPassword" autocomplete="current-password" class="input"
                   [class.invalid]="form.controls.currentPassword.invalid && form.controls.currentPassword.touched" />
            @if (form.controls.currentPassword.invalid && form.controls.currentPassword.touched) { <p class="field-error">Required.</p> }
          </div>
          <div class="field">
            <label for="np">New password</label>
            <input id="np" type="password" appPasswordToggle formControlName="newPassword" autocomplete="new-password" class="input"
                   [class.invalid]="form.controls.newPassword.invalid && form.controls.newPassword.touched" />
            <p class="mt-1 text-xs text-muted">{{ hint }}</p>
            @if (form.controls.newPassword.invalid && form.controls.newPassword.touched) { <p class="field-error">Password does not meet the requirements.</p> }
          </div>
          <div class="field">
            <label for="cp">Confirm new password</label>
            <input id="cp" type="password" appPasswordToggle formControlName="confirm" autocomplete="new-password" class="input"
                   [class.invalid]="form.controls.confirm.invalid && form.controls.confirm.touched" />
            @if (form.controls.confirm.hasError('mismatch') && form.controls.confirm.touched) { <p class="field-error">Passwords do not match.</p> }
          </div>
          <div class="flex items-center gap-3">
            <button type="submit" class="btn-primary" [disabled]="loading()">Update password</button>
            @if (!forced()) { <a routerLink="/profile" class="btn-ghost">Cancel</a> }
            @else { <button type="button" class="btn-ghost" (click)="signOut()">Sign out</button> }
          </div>
        </form>
      </div>
    </div>`,
})
export class ChangePassword {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  protected readonly hint = PASSWORD_HINT;
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly forced = () => this.auth.user()?.mustChangePassword ?? false;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    currentPassword: ['', Validators.required],
    newPassword: ['', [Validators.required, passwordPolicy]],
    confirm: ['', [Validators.required, matchesControl('newPassword')]],
  });

  constructor() {
    // Re-check the confirmation whenever the new password changes.
    this.form.controls.newPassword.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.form.controls.confirm.updateValueAndValidity());
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.loading()) return;
    this.loading.set(true);
    this.error.set(null);
    const { currentPassword, newPassword } = this.form.getRawValue();
    this.auth.changePassword(currentPassword, newPassword).subscribe({
      next: () => { this.toast.success('Password updated.'); void this.router.navigate(['/overview']); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }

  protected signOut(): void { this.auth.logout().subscribe(); }
}
