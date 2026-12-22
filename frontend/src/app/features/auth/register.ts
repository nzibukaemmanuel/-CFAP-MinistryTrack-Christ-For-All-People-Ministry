import { ChangeDetectionStrategy, Component, inject, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { errorMessage } from '../../shared/util/errors';
import { PasswordToggle } from '../../shared/components/password-toggle';
import { EngagementApi } from '../portal/engagement.api';
import { HumanCheck } from '../portal/human-check';

/** Members ask for an account. Nobody can sign in until an administrator approves the request. */
@Component({
  selector: 'app-register',
  imports: [ReactiveFormsModule, RouterLink, HumanCheck, PasswordToggle],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 class="mb-1 text-lg font-semibold">Create an account</h2>
    @if (done()) {
      <div role="status" class="rounded-lg border border-success/40 bg-success/10 p-3 text-sm text-success">
        Thank you. Your request has been received. You will be able to sign in once an administrator approves it.</div>
    } @else {
      <p class="mb-4 text-sm text-muted">Fill in your details. An administrator will approve your account before you can sign in.</p>
      <form [formGroup]="form" (ngSubmit)="send()" novalidate class="relative space-y-4">
        @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="grid gap-4 sm:grid-cols-2">
          <div class="field"><label for="rg-first">First name</label><input id="rg-first" class="input" formControlName="firstName" maxlength="80" autocomplete="given-name" [class.invalid]="bad('firstName')" />
            @if (bad('firstName')) { <p class="field-error">Enter your first name.</p> }</div>
          <div class="field"><label for="rg-last">Last name</label><input id="rg-last" class="input" formControlName="lastName" maxlength="80" autocomplete="family-name" [class.invalid]="bad('lastName')" />
            @if (bad('lastName')) { <p class="field-error">Enter your last name.</p> }</div>
        </div>
        <div class="field"><label for="rg-email">Email</label><input id="rg-email" type="email" class="input" formControlName="email" autocomplete="email" [class.invalid]="bad('email')" />
          @if (bad('email')) { <p class="field-error">Enter a valid email address.</p> }</div>
        <div class="field"><label for="rg-phone">Phone (optional)</label><input id="rg-phone" class="input" formControlName="phone" maxlength="30" autocomplete="tel" /></div>
        <div class="field"><label for="rg-pw">Choose a password</label>
          <input id="rg-pw" type="password" appPasswordToggle class="input" formControlName="password" autocomplete="new-password" [class.invalid]="bad('password')" />
          <p class="mt-1 text-xs text-muted">At least 10 characters with upper-case, lower-case and a digit.</p>
          @if (bad('password')) { <p class="field-error">Use at least 10 characters with upper-case, lower-case and a digit.</p> }</div>
        <app-human-check />
        <label class="flex items-start gap-2 text-sm"><input type="checkbox" class="mt-1" formControlName="consent" />
          <span>I agree that the church keeps my name, email and phone to manage my account.</span></label>
        @if (bad('consent')) { <p class="field-error">Please tick the box to continue.</p> }
        <button type="submit" class="btn-primary w-full" [disabled]="sending()">{{ sending() ? 'Sending…' : 'Request account' }}</button>
      </form>
    }
    <p class="mt-4 text-center text-sm"><a routerLink="/login" class="text-brand underline dark:text-white">Back to sign in</a></p>`,
})
export class Register {
  private readonly api = inject(EngagementApi);
  private readonly check = viewChild(HumanCheck);
  protected readonly done = signal(false);
  protected readonly sending = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    firstName: ['', [Validators.required, Validators.maxLength(80)]], lastName: ['', [Validators.required, Validators.maxLength(80)]],
    email: ['', [Validators.required, Validators.email, Validators.maxLength(160)]], phone: [''],
    password: ['', [Validators.required, Validators.minLength(10), Validators.pattern(/^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).+$/)]],
    consent: [false, Validators.requiredTrue],
  });

  protected bad(n: keyof typeof this.form.controls): boolean { const c = this.form.controls[n]; return c.invalid && (c.touched || c.dirty); }

  protected send(): void {
    this.form.markAllAsTouched();
    const proof = this.check()?.proof();
    if (this.form.invalid || this.sending()) return;
    if (!proof) { this.error.set('Please answer the quick check.'); return; }
    this.sending.set(true); this.error.set(null);
    const v = this.form.getRawValue();
    this.api.register({ ...v, firstName: v.firstName.trim(), lastName: v.lastName.trim(), email: v.email.trim(), phone: v.phone.trim() || undefined, ...proof }).subscribe({
      next: () => { this.sending.set(false); this.done.set(true); },
      error: e => { this.sending.set(false); this.error.set(errorMessage(e)); this.check()?.refresh(); },
    });
  }
}
