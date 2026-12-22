import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { PageResponse } from '../../core/models/api.models';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/services/toast.service';
import { PAGE_SIZE, Pager } from '../../shared/components/pager';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { errorMessage } from '../../shared/util/errors';
import { FeedbackApi, FeedbackCategory, FeedbackItem } from './feedback.api';

const LABELS: Record<FeedbackCategory, string> = { SUGGESTION: 'Suggestion', PROBLEM: 'Problem', PRAISE: 'Praise', QUESTION: 'Question' };

/** Everyone can send feedback to church leadership (optionally anonymously). People with FEEDBACK_VIEW also see the inbox. */
@Component({
  selector: 'app-feedback-page',
  imports: [ReactiveFormsModule, DatePipe, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-3xl space-y-6">
      <div><h2 class="text-2xl font-bold">Feedback</h2><p class="text-sm text-muted">Tell church leadership what is working, what is not, or what you would like to see.</p></div>

      <form class="card space-y-4 p-5" [formGroup]="form" (ngSubmit)="send()" novalidate>
        @if (formError()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ formError() }}</div> }
        <div class="field"><label for="fb-cat">Type</label>
          <select id="fb-cat" class="input" formControlName="category">@for (c of categories; track c[0]) { <option [value]="c[0]">{{ c[1] }}</option> }</select></div>
        <div class="field"><label for="fb-sub">Subject</label>
          <input id="fb-sub" class="input" formControlName="subject" maxlength="150" />
          @if (invalid('subject')) { <p class="field-error">Enter a short subject.</p> }</div>
        <div class="field"><label for="fb-msg">Your message</label>
          <textarea id="fb-msg" class="input min-h-32" formControlName="message" maxlength="4000"></textarea>
          @if (invalid('message')) { <p class="field-error">Write your message.</p> }</div>
        <label class="flex items-start gap-2 text-sm"><input type="checkbox" class="mt-1" formControlName="anonymous" />
          <span>Send anonymously. Your name is not stored with the message, so nobody can find out who wrote it.</span></label>
        <button type="submit" class="btn-primary" [disabled]="sending()">{{ sending() ? 'Sending...' : 'Send feedback' }}</button>
      </form>

      @if (canView) {
        <div class="card">
          <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line p-4">
            <h3 class="font-semibold">Inbox</h3>
            <div class="field"><label class="sr-only" for="fb-status">Show</label>
              <select id="fb-status" class="input w-auto" (change)="filter($event)"><option value="NEW">New</option><option value="">All</option><option value="REVIEWED">Reviewed</option></select></div>
          </div>
          @if (inboxError()) { <p role="alert" class="p-4 text-sm text-danger">{{ inboxError() }}</p> }
          <ul class="divide-y divide-line">
            @for (f of page()?.items; track f.id) {
              <li class="space-y-1 p-4 text-sm">
                <div class="flex flex-wrap items-center gap-2"><span class="badge">{{ label(f.category) }}</span><strong>{{ f.subject }}</strong>
                  @if (f.status === 'REVIEWED') { <span class="text-xs text-muted">Reviewed by {{ f.reviewedBy }}</span> }
                  <span class="ml-auto"><app-row-actions [items]="actions(f)" label="Actions for this feedback" /></span></div>
                <p class="whitespace-pre-line">{{ f.message }}</p>
                <p class="text-xs text-muted">{{ f.from ?? 'Anonymous' }} · {{ f.createdAt | date: 'medium' }}</p>
              </li>
            } @empty { <li class="p-4 text-muted">No feedback here.</li> }
          </ul>
          @if (page(); as p) { <div class="border-t border-line p-3"><app-pager [page]="p.page" [total]="p.totalItems" noun="message" (pageChange)="go($event)" /></div> }
        </div>
      }
    </section>`,
})
export class FeedbackPage {
  private readonly api = inject(FeedbackApi);
  private readonly toast = inject(ToastService);
  protected readonly canView = inject(AuthService).hasPermission('FEEDBACK_VIEW');
  protected readonly categories = Object.entries(LABELS);
  protected readonly sending = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly inboxError = signal<string | null>(null);
  protected readonly page = signal<PageResponse<FeedbackItem> | null>(null);
  private status = 'NEW';

  protected readonly form = inject(FormBuilder).nonNullable.group({
    category: ['SUGGESTION' as FeedbackCategory],
    subject: ['', [Validators.required, Validators.maxLength(150)]],
    message: ['', [Validators.required, Validators.maxLength(4000)]],
    anonymous: [false],
  });

  constructor() { if (this.canView) this.load(); }

  protected label(c: FeedbackCategory): string { return LABELS[c]; }
  protected invalid(n: 'subject' | 'message'): boolean { const c = this.form.controls[n]; return c.invalid && (c.touched || c.dirty); }

  protected send(): void {
    this.form.markAllAsTouched();
    const v = this.form.getRawValue();
    if (!v.subject.trim() || !v.message.trim()) return;
    this.sending.set(true); this.formError.set(null);
    this.api.submit({ ...v, subject: v.subject.trim(), message: v.message.trim() }).subscribe({
      next: r => { this.sending.set(false); this.toast.success(r.message); this.form.reset({ category: 'SUGGESTION', subject: '', message: '', anonymous: false }); if (this.canView) this.load(); },
      error: e => { this.sending.set(false); this.formError.set(errorMessage(e)); },
    });
  }

  private pageNo = 0;
  protected go(p: number): void { this.pageNo = p; this.load(); }
  protected actions(f: FeedbackItem): RowAction[] {
    return [{ label: 'Mark as reviewed', hidden: f.status !== 'NEW', run: () => this.markReviewed(f) }];
  }
  protected filter(ev: Event): void { this.status = (ev.target as HTMLSelectElement).value; this.pageNo = 0; this.load(); }

  private load(): void {
    this.api.list(this.status, this.pageNo, PAGE_SIZE).subscribe({ next: p => { this.page.set(p); this.inboxError.set(null); }, error: e => this.inboxError.set(errorMessage(e)) });
  }

  protected markReviewed(f: FeedbackItem): void {
    this.api.review(f.id).subscribe({ next: () => this.load(), error: e => this.toast.error(errorMessage(e)) });
  }
}
