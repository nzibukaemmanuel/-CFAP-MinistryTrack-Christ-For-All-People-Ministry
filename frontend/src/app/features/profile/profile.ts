import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { LoginEvent } from '../../core/auth/auth.models';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/services/toast.service';
import { MembershipApi, Participation } from '../membership/membership.api';
import { errorMessage } from '../../shared/util/errors';

@Component({
  selector: 'app-profile',
  imports: [ReactiveFormsModule, RouterLink, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-3xl space-y-6">
      <h2 class="text-2xl font-bold">My profile</h2>
      @if (part(); as p) {
        <div class="card p-5">
          <h3 class="font-semibold">My participation</h3>
          <div class="mt-3 grid gap-4 sm:grid-cols-2">
            <div><h4 class="text-sm text-muted">My departments</h4>
              <ul class="mt-1 space-y-1 text-sm">@for (d of p.departments; track d.ministryId) { <li><a [routerLink]="['/ministries', d.ministryId]" class="underline">{{ d.name }}</a> <span class="text-xs text-muted">· {{ d.role === 'LEADER' ? 'Leader' : d.role === 'COORDINATOR' ? 'Coordinator' : 'Member' }} since {{ d.joinedOn | date: 'mediumDate' }}</span></li> } @empty { <li class="text-muted">You are not in a department yet. <a routerLink="/membership" class="underline">Find one to join</a>.</li> }</ul></div>
            <div><h4 class="text-sm text-muted">Attendance recorded for me</h4>
              <p class="mt-1 text-sm">Present at <strong>{{ p.sessionsAttended }}</strong> of {{ p.sessionsRecorded }} recorded sessions.</p></div>
          </div>
          @if (p.recent.length > 0) {
            <ul class="mt-3 divide-y divide-line text-sm">@for (r of p.recent; track $index) { <li class="flex flex-wrap justify-between gap-2 py-2"><a [routerLink]="['/activities', r.activityId]" class="underline">{{ r.activity }}</a><span class="text-muted">{{ r.department }} · {{ r.date | date: 'mediumDate' }} · {{ r.present ? 'Present' : 'Absent' }}</span></li> }</ul>
          }
        </div>
      }
      <div class="card p-5">
        <form [formGroup]="form" (ngSubmit)="save()" novalidate class="space-y-4">
          <div class="field"><label for="p-email">Email</label><input id="p-email" class="input" [value]="auth.user()?.email" readonly /></div>
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field"><label for="p-first">First name</label>
              <input id="p-first" formControlName="firstName" class="input" [class.invalid]="form.controls.firstName.invalid && form.controls.firstName.touched" />
              @if (form.controls.firstName.invalid && form.controls.firstName.touched) { <p class="field-error">Required.</p> }</div>
            <div class="field"><label for="p-last">Last name</label>
              <input id="p-last" formControlName="lastName" class="input" [class.invalid]="form.controls.lastName.invalid && form.controls.lastName.touched" />
              @if (form.controls.lastName.invalid && form.controls.lastName.touched) { <p class="field-error">Required.</p> }</div>
          </div>
          <div class="field"><label for="p-phone">Phone</label><input id="p-phone" formControlName="phone" class="input" /></div>
          <div class="flex flex-wrap items-center gap-3">
            <button type="submit" class="btn-primary" [disabled]="saving()">Save changes</button>
            <a routerLink="/change-password" class="btn-ghost">Change password</a>
            <a routerLink="/security" class="btn-ghost">Two-step sign-in</a>
          </div>
        </form>
      </div>
      <div class="card p-5">
        <h3 class="mb-3 font-semibold">Recent sign-in activity</h3>
        <ul class="divide-y divide-line text-sm">
          @for (e of events(); track e.occurredAt) {
            <li class="flex flex-wrap items-center justify-between gap-2 py-2">
              <span>{{ e.occurredAt | date: 'medium' }} &middot; {{ e.ipAddress ?? 'unknown IP' }}</span>
              @if (e.success) { <span class="badge bg-success/15 text-success">Success</span> }
              @else { <span class="badge bg-danger/15 text-danger">Failed</span> }
            </li>
          } @empty { <li class="py-2 text-muted">No activity recorded.</li> }
        </ul>
      </div>
    </section>`,
})
export class Profile {
  protected readonly auth = inject(AuthService);
  private readonly toast = inject(ToastService);
  protected readonly saving = signal(false);
  protected readonly events = signal<LoginEvent[]>([]);
  protected readonly part = signal<Participation | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    firstName: [this.auth.user()?.firstName ?? '', [Validators.required, Validators.maxLength(100)]],
    lastName: [this.auth.user()?.lastName ?? '', [Validators.required, Validators.maxLength(100)]],
    phone: [this.auth.user()?.phone ?? '', Validators.maxLength(40)],
  });

  constructor() {
    inject(MembershipApi).me().subscribe({ next: p => this.part.set(p), error: () => this.part.set(null) });
    this.auth.loginHistory(0, 8).subscribe({ next: p => this.events.set(p.items), error: () => this.events.set([]) });
  }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) return;
    this.saving.set(true);
    const v = this.form.getRawValue();
    this.auth.updateProfile({ firstName: v.firstName, lastName: v.lastName, phone: v.phone.trim() || null }).subscribe({
      next: () => { this.toast.success('Profile updated.'); this.saving.set(false); },
      error: e => { this.toast.error(errorMessage(e)); this.saving.set(false); },
    });
  }
}
