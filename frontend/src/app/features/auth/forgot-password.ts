import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { errorMessage } from '../../shared/util/errors';

@Component({
  selector: 'app-forgot-password',
  imports: [ReactiveFormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 class="mb-1 text-lg font-semibold">Reset your password</h2>
    <p class="mb-4 text-sm text-muted">Enter your email and we will send a reset link if an account exists.</p>
    @if (message()) {
      <div role="status" class="rounded-lg border border-success/40 bg-success/10 p-3 text-sm text-success">{{ message() }}</div>
    } @else {
      <form [formGroup]="form" (ngSubmit)="submit()" novalidate class="space-y-4">
        @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="field">
          <label for="email">Email</label>
          <input id="email" type="email" formControlName="email" autocomplete="email" class="input"
                 [class.invalid]="form.controls.email.invalid && form.controls.email.touched" />
          @if (form.controls.email.invalid && form.controls.email.touched) { <p class="field-error">Enter a valid email address.</p> }
        </div>
        <button type="submit" class="btn-primary w-full" [disabled]="loading()">Send reset link</button>
      </form>
    }
    <p class="mt-4 text-center text-sm"><a routerLink="/login" class="text-brand underline dark:text-white">Back to sign in</a></p>`,
})
export class ForgotPassword {
  private readonly auth = inject(AuthService);
  protected readonly loading = signal(false);
  protected readonly message = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({ email: ['', [Validators.required, Validators.email]] });

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.loading()) return;
    this.loading.set(true);
    this.auth.forgotPassword(this.form.getRawValue().email).subscribe({
      next: m => this.message.set(m),
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }
}
