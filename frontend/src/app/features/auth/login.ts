import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Session } from '../../core/auth/auth.models';
import { errorMessage } from '../../shared/util/errors';
import { PasswordToggle } from '../../shared/components/password-toggle';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, RouterLink, PasswordToggle],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (challenge()) {
      <h2 class="mb-1 text-lg font-semibold">Two-step sign-in</h2>
      <p class="mb-4 text-sm text-muted">Enter the 6-digit code from your authenticator app. If you lost your phone, enter one of your recovery codes instead.</p>
      <form [formGroup]="codeForm" (ngSubmit)="verify()" novalidate class="space-y-4">
        @if (error()) { <div role="alert" class="rounded-lg border border-danger/40 bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="field"><label for="mfa-code">Authentication code</label>
          <input id="mfa-code" formControlName="code" class="input font-mono tracking-widest" autocomplete="one-time-code" inputmode="text" maxlength="32" autofocus />
          @if (codeForm.controls.code.invalid && codeForm.controls.code.touched) { <p class="field-error">Enter your code.</p> }</div>
        <button type="submit" class="btn-primary w-full" [disabled]="loading()">{{ loading() ? 'Checking…' : 'Verify' }}</button>
        <p class="text-center text-sm"><button type="button" class="text-brand underline dark:text-white" (click)="back()">Back to sign in</button></p>
      </form>
    } @else {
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
      <p class="text-center text-sm text-muted">New member? <a routerLink="/register" class="text-brand underline dark:text-white">Create an account</a></p>
    </form>
    }`,
})
export class Login {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly challenge = signal<string | null>(null);
  protected readonly codeForm = this.fb.nonNullable.group({ code: ['', Validators.required] });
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
        if (s.mfaRequired && s.mfaToken) { this.challenge.set(s.mfaToken); this.loading.set(false); return; }
        this.enter(s);
      },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }

  protected verify(): void {
    this.codeForm.markAllAsTouched();
    const token = this.challenge();
    if (this.codeForm.invalid || this.loading() || !token) return;
    this.loading.set(true);
    this.error.set(null);
    this.auth.verifyMfa(token, this.codeForm.controls.code.value.trim()).subscribe({
      next: s => this.enter(s),
      error: e => {
        this.error.set(errorMessage(e));
        this.loading.set(false);
        // a timed-out or used-up challenge cannot be retried: start again from the password
        if (e?.error?.code === 'MFA_CHALLENGE_EXPIRED' || e?.code === 'MFA_CHALLENGE_EXPIRED') this.challenge.set(null);
      },
    });
  }

  protected back(): void { this.challenge.set(null); this.error.set(null); this.codeForm.reset(); }

  private enter(s: Session): void {
    const wanted = this.route.snapshot.queryParamMap.get('returnUrl') ?? '/overview';
    const target = s.user.mustChangePassword ? '/change-password' : s.mfaSetupRequired ? '/security' : wanted;
    void this.router.navigateByUrl(target.startsWith('/') && !target.startsWith('//') ? target : '/overview');
  }
}
