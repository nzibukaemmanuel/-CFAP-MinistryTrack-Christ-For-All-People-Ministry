import { ChangeDetectionStrategy, Component, computed, inject, input, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, of } from 'rxjs';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { errorMessage } from '../../shared/util/errors';
import { EngagementApi } from './engagement.api';
import { HumanCheck } from './human-check';

/** "I'm coming": a visitor tells the church they plan to attend an event. Needs no account. */
@Component({
  selector: 'app-portal-signup',
  imports: [ReactiveFormsModule, HumanCheck],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (coming() > 0) { <p class="text-sm text-muted">{{ coming() }} {{ coming() === 1 ? 'person has' : 'people have' }} said they are coming.</p> }
    @if (done()) {
      <p role="status" class="rounded-lg bg-success/10 p-3 text-sm text-success">Thank you, we will look out for you. You can update your sign-up by sending the form again with the same contact.</p>
    } @else if (!open()) {
      <button type="button" class="btn-ghost" (click)="open.set(true)">I'm coming</button>
    } @else {
      <form [formGroup]="form" (ngSubmit)="send()" novalidate class="relative space-y-3 rounded-xl border border-line p-3">
        <p class="text-sm font-semibold">Let us know you are coming</p>
        @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-2 text-sm text-danger">{{ error() }}</div> }
        <div class="field"><label [for]="uid + 'n'">Your name</label><input [id]="uid + 'n'" class="input" formControlName="name" maxlength="100" autocomplete="name" [class.invalid]="bad('name')" />
          @if (bad('name')) { <p class="field-error">Enter your name.</p> }</div>
        <div class="field"><label [for]="uid + 'c'">Email or phone number</label><input [id]="uid + 'c'" class="input" formControlName="contact" maxlength="160" autocomplete="email" [class.invalid]="bad('contact')" />
          @if (bad('contact')) { <p class="field-error">Enter an email address or phone number.</p> }</div>
        <div class="field"><label [for]="uid + 'g'">How many people (including you)?</label>
          <input [id]="uid + 'g'" type="number" min="1" max="10" class="input w-24" formControlName="guests" [class.invalid]="bad('guests')" />
          @if (bad('guests')) { <p class="field-error">Between 1 and 10.</p> }</div>
        <app-human-check />
        <label class="flex items-start gap-2 text-xs"><input type="checkbox" class="mt-0.5" formControlName="consent" />
          <span>I agree that the church keeps my name and contact only to plan for this event. They are deleted 30 days after it.</span></label>
        @if (bad('consent')) { <p class="field-error">Please tick the box to continue.</p> }
        <div class="flex gap-2"><button type="submit" class="btn-primary" [disabled]="sending()">{{ sending() ? 'Sending…' : 'Send' }}</button>
          <button type="button" class="btn-ghost" (click)="open.set(false)">Cancel</button></div>
      </form>
    }`,
})
export class PortalSignup {
  /** 'events' for an approved activity, 'event-posts' for an event written by staff. */
  readonly target = input.required<'events' | 'event-posts'>();
  readonly eventId = input.required<string>();
  private static next = 0;
  private readonly api = inject(EngagementApi);
  private readonly check = viewChild(HumanCheck);
  private readonly counts = toSignal(this.api.signupCounts().pipe(catchError(() => of({} as Record<string, number>))), { initialValue: {} as Record<string, number> });
  private readonly justNow = signal<number | null>(null);
  protected readonly coming = computed(() => this.justNow() ?? this.counts()[this.eventId()] ?? 0);
  protected readonly uid = `su${PortalSignup.next++}-`;
  protected readonly open = signal(false);
  protected readonly done = signal(false);
  protected readonly sending = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(100)]],
    contact: ['', [Validators.required, Validators.maxLength(160)]],
    guests: [1, [Validators.required, Validators.min(1), Validators.max(10)]],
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
    this.api.signUp(this.target(), this.eventId(), { ...v, name: v.name.trim(), contact: v.contact.trim(), ...proof }).subscribe({
      next: c => { this.sending.set(false); this.done.set(true); this.justNow.set(c.people); },
      error: e => { this.sending.set(false); this.error.set(errorMessage(e)); this.check()?.refresh(); },
    });
  }
}
