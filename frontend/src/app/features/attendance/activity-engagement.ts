import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { AttendanceApi, Engagement } from './attendance.api';
import { FeedbackDialog } from './attendance-dialogs';

/** Interest registration before an activity and anonymous feedback after it, with statistics for those allowed to see them. */
@Component({
  selector: 'app-activity-engagement',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (e(); as d) {
      @if (d.canRegisterInterest || d.canGiveFeedback || d.feedbackCount !== undefined || d.interestCount) {
        <div class="card">
          <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line p-4">
            <h3 class="font-semibold">Interest and feedback</h3>
            <div class="flex gap-2">
              @if (d.canRegisterInterest) { <button type="button" class="btn-ghost" (click)="toggleInterest(d)">{{ d.interested ? 'Withdraw interest' : "I'm interested" }}</button> }
              @if (d.canGiveFeedback) { <button type="button" class="btn-primary" (click)="feedback(d)">{{ d.mine ? 'Update my feedback' : 'Give feedback' }}</button> }
            </div>
          </div>
          <div class="space-y-2 p-4 text-sm">
            @if (d.interestCount !== undefined) { <p><span class="text-muted">People interested:</span> {{ d.interestCount }}</p> }
            @if (d.mine) { <p><span class="text-muted">Your rating:</span> {{ d.mine.rating }} / 5</p> }
            @if (d.feedbackCount !== undefined) {
              <p><span class="text-muted">Feedback:</span> {{ d.feedbackCount }} response{{ d.feedbackCount === 1 ? '' : 's' }}@if (d.averageRating !== undefined) { , average {{ d.averageRating }} / 5 }</p>
              @for (c of d.comments ?? []; track $index) { <blockquote class="border-l-2 border-line pl-3 text-muted">{{ c }}</blockquote> }
            }
          </div>
        </div>
      }
    }`,
})
export class ActivityEngagementPanel {
  readonly activityId = input.required<string>();
  private readonly api = inject(AttendanceApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);
  protected readonly e = signal<Engagement | null>(null);

  constructor() { effect(() => this.api.engagement(this.activityId()).subscribe({ next: d => this.e.set(d), error: () => this.e.set(null) })); }

  protected toggleInterest(d: Engagement): void {
    this.api.setInterest(this.activityId(), !d.interested).subscribe({ next: r => this.e.set(r), error: err => this.toast.error(errorMessage(err)) });
  }
  protected feedback(d: Engagement): void {
    this.dialog.open(FeedbackDialog, { data: { activityId: this.activityId(), current: d.mine }, width: '440px' }).afterClosed()
      .subscribe((r: Engagement | undefined) => { if (r) { this.e.set(r); this.toast.success('Thank you for your feedback.'); } });
  }
}
