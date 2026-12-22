import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { errorMessage } from '../../shared/util/errors';
import { EngagementApi, SignupList } from './engagement.api';

export interface SignupsData { title: string; activityId?: string; postId?: string; }

/** Who said "I'm coming" to one event. Names and contacts disappear 30 days after the event; the head-count stays. */
@Component({
  selector: 'app-signups-dialog',
  imports: [MatDialogModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Who is coming: {{ data.title }}</h2>
    <mat-dialog-content>
      @if (error()) { <p role="alert" class="text-danger">{{ error() }}</p> }
      @else if (list(); as l) {
        <p class="mb-3 text-sm"><strong>{{ l.people }}</strong> {{ l.people === 1 ? 'sign-up' : 'sign-ups' }}, <strong>{{ l.guests }}</strong> {{ l.guests === 1 ? 'person' : 'people' }} in total.</p>
        @if (!l.contactsKept && l.people > 0) { <p class="mb-3 rounded-lg bg-brand/10 p-3 text-sm">Names and contacts were removed 30 days after the event. Only the numbers are kept.</p> }
        @if (l.contactsKept) {
          <table class="w-full text-left text-sm"><caption class="sr-only">People coming</caption>
            <thead><tr class="border-b border-line text-xs uppercase text-muted"><th scope="col" class="p-2">Name</th><th scope="col" class="p-2">Contact</th><th scope="col" class="p-2">People</th><th scope="col" class="p-2">Signed up</th></tr></thead>
            <tbody>@for (s of l.items; track s.id) { <tr class="border-b border-line last:border-0"><td class="p-2">{{ s.name }}</td><td class="p-2">{{ s.contact }}</td><td class="p-2">{{ s.guests }}</td><td class="p-2">{{ s.createdAt | date: 'mediumDate' }}</td></tr> }</tbody></table>
        } @else if (l.people === 0) { <p class="text-muted">Nobody has signed up yet.</p> }
      } @else { <div class="skeleton h-20 w-full"></div> }
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button type="button" class="btn-primary" mat-dialog-close>Close</button></mat-dialog-actions>`,
})
export class SignupsDialog {
  protected readonly data = inject<SignupsData>(MAT_DIALOG_DATA);
  protected readonly list = signal<SignupList | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    inject(EngagementApi).signups({ activityId: this.data.activityId, postId: this.data.postId }).subscribe({ next: l => this.list.set(l), error: e => this.error.set(errorMessage(e)) });
  }
}
