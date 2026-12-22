import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { DomSanitizer, SafeUrl } from '@angular/platform-browser';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { MfaSetup, MfaStatus, SecurityApi } from './security.api';

type View = 'overview' | 'setup' | 'codes' | 'disable' | 'regenerate';

/** Two-step sign-in with an authenticator app: turn on, recovery codes, turn off. */
@Component({
  selector: 'app-security-page',
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4">
      <div><h2 class="text-2xl font-bold">Two-step sign-in</h2>
        <p class="text-sm text-muted">After your password, you also enter a short code from an authenticator app on your phone. A stolen password alone then cannot open your account.</p></div>
      @if (auth.mfaSetupRequired()) {
        <div role="alert" class="rounded-lg border border-warning/40 bg-warning/10 p-3 text-sm">Your church requires two-step sign-in. Set it up now to continue using the system.</div>
      }
      @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }

      @if (!status()) { <div class="skeleton h-32 w-full"></div> }
      @else {
        @switch (view()) {
          @case ('setup') {
            <div class="card space-y-4 p-5">
              <h3 class="font-semibold">Set up your authenticator app</h3>
              <ol class="list-decimal space-y-1 pl-5 text-sm">
                <li>Install an authenticator app such as Google Authenticator, Microsoft Authenticator or Authy.</li>
                <li>Scan this picture with the app, or type the key into it by hand.</li>
                <li>Enter the 6-digit code the app shows, then press Turn on.</li>
              </ol>
              @if (setup(); as s) {
                <div class="flex flex-wrap items-center gap-4">
                  <img [src]="qr()" width="176" height="176" alt="QR code to scan with your authenticator app" class="rounded-lg border border-line bg-white p-1" />
                  <div class="min-w-0 text-sm"><p class="text-muted">Or enter this key by hand:</p><p class="break-all font-mono text-base tracking-wider" data-testid="mfa-secret">{{ s.secret }}</p></div>
                </div>
              }
              <form [formGroup]="codeForm" (ngSubmit)="confirm()" novalidate class="flex flex-wrap items-end gap-3">
                <div class="field"><label for="mfa-code">6-digit code</label>
                  <input id="mfa-code" class="input w-40 font-mono tracking-widest" formControlName="code" inputmode="numeric" autocomplete="one-time-code" maxlength="6" /></div>
                <button type="submit" class="btn-primary" [disabled]="busy()">Turn on</button>
                <button type="button" class="btn-ghost" (click)="view.set('overview')">Cancel</button>
              </form>
            </div>
          }
          @case ('codes') {
            <div class="card space-y-4 p-5">
              <h3 class="font-semibold">Save your recovery codes</h3>
              <p class="text-sm">If you lose your phone, each of these codes lets you sign in once. They are shown only now. Keep them somewhere safe, apart from your phone.</p>
              <ul class="grid grid-cols-2 gap-2 font-mono text-sm" data-testid="recovery-codes">@for (c of codes(); track c) { <li class="rounded border border-line px-3 py-1.5">{{ c }}</li> }</ul>
              <div class="flex flex-wrap gap-2">
                <button type="button" class="btn-ghost" (click)="copy()">Copy codes</button>
                <button type="button" class="btn-ghost" (click)="download()">Download as a file</button>
                <button type="button" class="btn-primary" (click)="doneCodes()">I have saved them</button>
              </div>
            </div>
          }
          @case ('disable') {
            <form class="card space-y-4 p-5" [formGroup]="disableForm" (ngSubmit)="disable()" novalidate>
              <h3 class="font-semibold">Turn off two-step sign-in</h3>
              <div class="field"><label for="mfa-pw">Your password</label><input id="mfa-pw" type="password" class="input" formControlName="password" autocomplete="current-password" /></div>
              <div class="field"><label for="mfa-off-code">Code from your app, or a recovery code</label><input id="mfa-off-code" class="input font-mono" formControlName="code" autocomplete="one-time-code" maxlength="32" /></div>
              <div class="flex gap-2"><button type="submit" class="btn-danger" [disabled]="busy()">Turn off</button><button type="button" class="btn-ghost" (click)="view.set('overview')">Cancel</button></div>
            </form>
          }
          @case ('regenerate') {
            <form class="card space-y-4 p-5" [formGroup]="codeForm" (ngSubmit)="regenerate()" novalidate>
              <h3 class="font-semibold">Get new recovery codes</h3>
              <p class="text-sm text-muted">The old codes stop working as soon as you get new ones.</p>
              <div class="field"><label for="mfa-regen-code">Code from your app, or a recovery code</label><input id="mfa-regen-code" class="input font-mono" formControlName="code" autocomplete="one-time-code" maxlength="32" /></div>
              <div class="flex gap-2"><button type="submit" class="btn-primary" [disabled]="busy()">Get new codes</button><button type="button" class="btn-ghost" (click)="view.set('overview')">Cancel</button></div>
            </form>
          }
          @default {
            <div class="card space-y-3 p-5">
              @if (status()!.enabled) {
                <p class="flex items-center gap-2"><span class="badge bg-success/15 text-success">On</span> Your account is protected with an authenticator app.</p>
                <p class="text-sm text-muted">{{ status()!.recoveryCodesLeft }} recovery code{{ status()!.recoveryCodesLeft === 1 ? '' : 's' }} left.</p>
                <div class="flex flex-wrap gap-2">
                  <button type="button" class="btn-ghost" (click)="open('regenerate')">New recovery codes</button>
                  @if (!status()!.requiredByPolicy) { <button type="button" class="btn-ghost text-danger" (click)="open('disable')">Turn off</button> }
                </div>
                @if (status()!.requiredByPolicy) { <p class="text-xs text-muted">Two-step sign-in is required for everyone, so it cannot be turned off.</p> }
              } @else {
                <p class="flex items-center gap-2"><span class="badge bg-warning/15 text-warning">Off</span> Your account is protected by your password only.</p>
                <button type="button" class="btn-primary" (click)="begin()" [disabled]="busy()">Set up two-step sign-in</button>
              }
            </div>
          }
        }
      }
    </section>`,
})
export class SecurityPage {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(SecurityApi);
  private readonly toast = inject(ToastService);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly fb = inject(FormBuilder);

  protected readonly status = signal<MfaStatus | null>(null);
  protected readonly view = signal<View>('overview');
  protected readonly setup = signal<MfaSetup | null>(null);
  protected readonly qr = signal<SafeUrl | null>(null);
  protected readonly codes = signal<string[]>([]);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly codeForm = this.fb.nonNullable.group({ code: ['', [Validators.required]] });
  protected readonly disableForm = this.fb.nonNullable.group({ password: ['', Validators.required], code: ['', Validators.required] });

  constructor() { this.reload(); }

  private reload(): void {
    this.api.status().subscribe({ next: s => this.status.set(s), error: e => this.error.set(errorMessage(e)) });
  }

  protected open(v: View): void { this.error.set(null); this.codeForm.reset(); this.disableForm.reset(); this.view.set(v); }

  protected begin(): void {
    this.busy.set(true); this.error.set(null);
    this.api.setup().subscribe({
      next: s => {
        this.busy.set(false); this.setup.set(s); this.codeForm.reset();
        // our own server produced this picture; it is only ever shown in an <img>, where an SVG cannot run scripts
        this.qr.set(s.qrImage.startsWith('data:image/svg+xml;base64,') ? this.sanitizer.bypassSecurityTrustUrl(s.qrImage) : null);
        this.view.set('setup');
      },
      error: e => { this.busy.set(false); this.error.set(errorMessage(e)); },
    });
  }

  protected confirm(): void {
    this.codeForm.markAllAsTouched();
    if (this.codeForm.invalid || this.busy()) return;
    this.busy.set(true); this.error.set(null);
    this.api.confirm(this.codeForm.controls.code.value.trim()).subscribe({
      next: c => { this.busy.set(false); this.codes.set(c); this.setup.set(null); this.qr.set(null); this.view.set('codes'); this.reload(); },
      error: e => { this.busy.set(false); this.error.set(errorMessage(e)); },
    });
  }

  protected doneCodes(): void {
    this.codes.set([]);
    this.view.set('overview');
    // a session started before setup is still restricted; a refresh issues a fresh one that is not
    if (this.auth.mfaSetupRequired()) this.auth.refresh().subscribe({ error: () => undefined });
    this.toast.success('Two-step sign-in is on.');
  }

  protected disable(): void {
    this.disableForm.markAllAsTouched();
    if (this.disableForm.invalid || this.busy()) return;
    this.busy.set(true); this.error.set(null);
    const { password, code } = this.disableForm.getRawValue();
    this.api.disable(password, code.trim()).subscribe({
      next: s => { this.busy.set(false); this.status.set(s); this.view.set('overview'); this.toast.success('Two-step sign-in is off.'); },
      error: e => { this.busy.set(false); this.error.set(errorMessage(e)); },
    });
  }

  protected regenerate(): void {
    this.codeForm.markAllAsTouched();
    if (this.codeForm.invalid || this.busy()) return;
    this.busy.set(true); this.error.set(null);
    this.api.newRecoveryCodes(this.codeForm.controls.code.value.trim()).subscribe({
      next: c => { this.busy.set(false); this.codes.set(c); this.view.set('codes'); this.reload(); },
      error: e => { this.busy.set(false); this.error.set(errorMessage(e)); },
    });
  }

  protected copy(): void {
    void navigator.clipboard?.writeText(this.codes().join('\n')).then(() => this.toast.success('Codes copied.'), () => this.toast.error('Could not copy. Select the codes by hand instead.'));
  }

  protected download(): void {
    const blob = new Blob([`Recovery codes for ${this.auth.user()?.email ?? ''}\nEach code works once.\n\n${this.codes().join('\n')}\n`], { type: 'text/plain' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = 'recovery-codes.txt'; a.click();
    URL.revokeObjectURL(url);
  }
}
