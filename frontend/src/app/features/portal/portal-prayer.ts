import { ChangeDetectionStrategy, Component, inject, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { errorMessage } from '../../shared/util/errors';
import { EngagementApi } from './engagement.api';
import { HumanCheck } from './human-check';

/** Public prayer request form. Name and contact are optional; the request is read only by the prayer team. */
@Component({
  selector: 'app-portal-prayer',
  imports: [ReactiveFormsModule, HumanCheck],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-xl space-y-4">
      <div><h2 class="text-2xl font-bold">Prayer requests</h2><p class="text-sm text-muted">Tell us how we can pray for you. Only our prayer team will read it. You do not have to give your name.</p></div>
      @if (done()) {
        <div role="status" class="card space-y-2 p-5"><p class="font-semibold text-success">Thank you. We have received your request and will pray.</p>
          <button type="button" class="btn-ghost" (click)="again()">Send another request</button></div>
      } @else {
        <form class="card relative space-y-4 p-5" [formGroup]="form" (ngSubmit)="send()" novalidate>
          @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
          <div class="field"><label for="pr-text">Your prayer request</label>
            <textarea id="pr-text" class="input min-h-32" formControlName="request" maxlength="2000" [class.invalid]="bad('request')"></textarea>
            @if (bad('request')) { <p class="field-error">Please write your request (max 2000 characters).</p> }</div>
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field"><label for="pr-name">Your name (optional)</label><input id="pr-name" class="input" formControlName="name" maxlength="100" autocomplete="name" /></div>
            <div class="field"><label for="pr-contact">Email or phone (optional)</label><input id="pr-contact" class="input" formControlName="contact" maxlength="160" /></div>
          </div>
          <p class="-mt-2 text-xs text-muted">Give a contact only if you would like someone to follow up with you.</p>
          <app-human-check />
          <label class="flex items-start gap-2 text-sm"><input type="checkbox" class="mt-1" formControlName="consent" />
            <span>I agree that the prayer team may read my request and, if I gave a contact, reach me. My contact is removed when the request is closed.</span></label>
          @if (bad('consent')) { <p class="field-error">Please tick the box to continue.</p> }
          <button type="submit" class="btn-primary" [disabled]="sending()">{{ sending() ? 'Sending…' : 'Send request' }}</button>
        </form>
      }
    </section>`,
})
export class PortalPrayer {
  private readonly api = inject(EngagementApi);
  private readonly check = viewChild(HumanCheck);
  protected readonly done = signal(false);
  protected readonly sending = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    request: ['', [Validators.required, Validators.maxLength(2000)]], name: [''], contact: [''], consent: [false, Validators.requiredTrue],
  });

  protected bad(n: keyof typeof this.form.controls): boolean { const c = this.form.controls[n]; return c.invalid && (c.touched || c.dirty); }
  protected again(): void { this.form.reset({ request: '', name: '', contact: '', consent: false }); this.done.set(false); }

  protected send(): void {
    this.form.markAllAsTouched();
    const proof = this.check()?.proof();
    if (this.form.invalid || this.sending()) return;
    if (!proof) { this.error.set('Please answer the quick check.'); return; }
    this.sending.set(true); this.error.set(null);
    const v = this.form.getRawValue();
    this.api.prayer({ request: v.request.trim(), name: v.name.trim() || undefined, contact: v.contact.trim() || undefined, consent: v.consent, ...proof }).subscribe({
      next: () => { this.sending.set(false); this.done.set(true); },
      error: e => { this.sending.set(false); this.error.set(errorMessage(e)); this.check()?.refresh(); },
    });
  }
}
