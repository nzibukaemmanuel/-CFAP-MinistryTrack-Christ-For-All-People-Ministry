import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { errorMessage } from '../../shared/util/errors';
import { PasswordToggle } from '../../shared/components/password-toggle';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, RouterLink, PasswordToggle],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 class="mb-4 text-lg font-semibold">Sign in</h2>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate class="space-y-4">
      @if (error()) {
        <div role="alert" class="rounded-lg border border-danger/40 bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div>
      }
      <div class="field">
        <label for="email">Email</label>
        <input id="email" type="email" formControlName="email" autocomplete="username" class="input"
               [class.invalid]="invalid('email')" [attr.aria-invalid]="invalid('email')" />
        @if (invalid('email')) { <p class="field-error">Enter a valid email address.</p> }
      </div>
      <div class="field">
        <label for="password">Password</label>
        <input id="password" type="password" appPasswordToggle formControlName="password" autocomplete="current-password" class="input"
               [class.invalid]="invalid('password')" [attr.aria-invalid]="invalid('password')" />
        @if (invalid('password')) { <p class="field-error">Password is required.</p> }
      </div>
      <button type="submit" class="btn-primary w-full" [disabled]="loading()">{{ loading() ? 'Signing in…' : 'Sign in' }}</button>
      <p class="text-center text-sm"><a routerLink="/forgot-password" class="text-brand underline dark:text-white">Forgot your password?</a></p>
    </form>`,
})
export class Login {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = this.fb.nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required],
  });

  protected invalid(name: 'email' | 'password'): boolean {
    const c = this.form.controls[name];
    return c.invalid && (c.touched || c.dirty);
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.loading()) return;
    this.loading.set(true);
    this.error.set(null);
    const { email, password } = this.form.getRawValue();
    this.auth.login(email, password).subscribe({
      next: s => {
        const target = s.user.mustChangePassword ? '/change-password' : (this.route.snapshot.queryParamMap.get('returnUrl') ?? '/overview');
        void this.router.navigateByUrl(target.startsWith('/') && !target.startsWith('//') ? target : '/overview');
      },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }
}
