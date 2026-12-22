import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ApiResponse, Branding } from '../../core/models/api.models';
import { BrandingService } from '../../core/services/branding.service';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';

interface Switches { defaultRequiresApproval: boolean; emailNotifications: boolean; mfaRequired: boolean; address: string; serviceTimes: string; mapUrl: string; phone: string }
const HEX = /^#[0-9a-fA-F]{6}$/;

/** Church name, product name, brand colours and currency (System Administrator). Changes apply to the whole system and the public portal. */
@Component({
  selector: 'app-settings-page',
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4">
      <div><h2 class="text-2xl font-bold">Settings</h2><p class="text-sm text-muted">Name, colours and currency used across the staff system and the public portal.</p></div>
      <form class="card space-y-4 p-5" [formGroup]="form" (ngSubmit)="save()" novalidate>
        @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="field"><label for="s-app">System name</label><input id="s-app" class="input" formControlName="appName" maxlength="60" />
          @if (bad('appName')) { <p class="field-error">Enter a name (max 60 characters).</p> }</div>
        <div class="grid gap-4 sm:grid-cols-3">
          <div class="field sm:col-span-2"><label for="s-church">Church name</label><input id="s-church" class="input" formControlName="churchName" maxlength="120" />
            @if (bad('churchName')) { <p class="field-error">Enter the church name.</p> }</div>
          <div class="field"><label for="s-abbr">Abbreviation</label><input id="s-abbr" class="input" formControlName="churchAbbreviation" maxlength="12" />
            @if (bad('churchAbbreviation')) { <p class="field-error">Required (max 12).</p> }</div>
        </div>
        <div class="grid gap-4 sm:grid-cols-3">
          <div class="field"><label for="s-pri">Primary colour</label>
            <div class="flex items-center gap-2"><input type="color" class="h-10 w-12 cursor-pointer rounded border border-line" [value]="form.controls.primaryColor.value" (input)="pick('primaryColor', $event)" aria-label="Pick primary colour" />
              <input id="s-pri" class="input" formControlName="primaryColor" maxlength="7" /></div>
            @if (bad('primaryColor')) { <p class="field-error">Use a colour like #1D3461.</p> }</div>
          <div class="field"><label for="s-acc">Accent colour</label>
            <div class="flex items-center gap-2"><input type="color" class="h-10 w-12 cursor-pointer rounded border border-line" [value]="form.controls.accentColor.value" (input)="pick('accentColor', $event)" aria-label="Pick accent colour" />
              <input id="s-acc" class="input" formControlName="accentColor" maxlength="7" /></div>
            @if (bad('accentColor')) { <p class="field-error">Use a colour like #B8892F.</p> }</div>
          <div class="field"><label for="s-cur">Currency</label><input id="s-cur" class="input uppercase" formControlName="currency" maxlength="3" />
            @if (bad('currency')) { <p class="field-error">3 letters, e.g. RWF.</p> }</div>
        </div>
        <fieldset class="space-y-3 border-t border-line pt-4">
          <legend class="text-sm font-semibold">Visit us (shown on the public portal home page)</legend>
          <div class="field"><label for="s-addr">Address</label><input id="s-addr" class="input" formControlName="address" maxlength="200" /></div>
          <div class="field"><label for="s-times">Service times</label><textarea id="s-times" class="input min-h-16" formControlName="serviceTimes" maxlength="300" placeholder="Sunday 9:00 and 11:00"></textarea></div>
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field"><label for="s-map">Map link</label><input id="s-map" type="url" class="input" formControlName="mapUrl" maxlength="300" placeholder="https://maps.google.com/..." [class.invalid]="bad('mapUrl')" />
              @if (bad('mapUrl')) { <p class="field-error">The link must start with https://</p> }</div>
            <div class="field"><label for="s-phone">Phone</label><input id="s-phone" class="input" formControlName="phone" maxlength="40" /></div>
          </div>
        </fieldset>
        <fieldset class="space-y-3 border-t border-line pt-4">
          <legend class="text-sm font-semibold">How the system operates</legend>
          <label class="flex items-start gap-3 text-sm"><input type="checkbox" class="mt-1" formControlName="defaultRequiresApproval" />
            <span><span class="font-medium">New activities need approval</span><br /><span class="text-muted">When on, a submitted activity waits for the pastor or administrator. When off, it is approved as soon as the leader submits it. Activities already created keep the rule they were created under.</span></span></label>
          <label class="flex items-start gap-3 text-sm"><input type="checkbox" class="mt-1" formControlName="emailNotifications" />
            <span><span class="font-medium">Send email copies of notifications</span><br /><span class="text-muted">The master switch. Email also needs the mail server to be configured, and each person can still opt out on their Notifications page.</span></span></label>
          <label class="flex items-start gap-3 text-sm"><input type="checkbox" class="mt-1" formControlName="mfaRequired" />
            <span><span class="font-medium">Require two-step sign-in for everyone</span><br /><span class="text-muted">When on, everyone must set up an authenticator app, and is asked to do so at their next sign-in. Turn it on for your own account first (Profile, then Two-step sign-in), or this switch will refuse.</span></span></label>
        </fieldset>
        <div class="flex gap-2"><button type="submit" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save settings' }}</button></div>
      </form>
    </section>`,
})
export class SettingsPage {
  private readonly http = inject(HttpClient);
  private readonly branding = inject(BrandingService);
  private readonly toast = inject(ToastService);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    appName: ['', [Validators.required, Validators.maxLength(60)]],
    churchName: ['', [Validators.required, Validators.maxLength(120)]],
    churchAbbreviation: ['', [Validators.required, Validators.maxLength(12)]],
    primaryColor: ['#1D3461', [Validators.required, Validators.pattern(HEX)]],
    accentColor: ['#B8892F', [Validators.required, Validators.pattern(HEX)]],
    currency: ['', [Validators.required, Validators.pattern(/^[A-Za-z]{3}$/)]],
    defaultRequiresApproval: [true],
    emailNotifications: [false],
    mfaRequired: [false],
    address: [''], serviceTimes: [''], phone: [''],
    mapUrl: ['', [Validators.pattern(/^(https:\/\/\S+)?$/i)]],
  });

  constructor() {
    this.http.get<ApiResponse<Branding & Switches>>('/api/v1/settings').subscribe({
      next: r => this.form.patchValue(r.data), error: e => this.error.set(errorMessage(e)),
    });
  }

  protected bad(n: keyof typeof this.form.controls): boolean { const c = this.form.controls[n]; return c.invalid && (c.touched || c.dirty); }
  protected pick(n: 'primaryColor' | 'accentColor', ev: Event): void { this.form.controls[n].setValue((ev.target as HTMLInputElement).value); this.form.controls[n].markAsDirty(); }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    this.saving.set(true); this.error.set(null);
    this.http.put<ApiResponse<Branding & Switches>>('/api/v1/settings', { ...this.form.getRawValue(), currency: this.form.controls.currency.value.toUpperCase() }).subscribe({
      next: r => { this.saving.set(false); this.branding.apply(r.data); this.toast.success('Settings saved.'); },
      error: e => { this.saving.set(false); this.error.set(errorMessage(e)); },
    });
  }
}
