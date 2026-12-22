import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';

export interface ReasonData { title: string; label: string; confirm: string; /** Default true: the text must not be empty. */ required?: boolean; }

/** Asks for a short written reason (used when a reviewer sends a proposal back). */
@Component({
  selector: 'app-reason-dialog',
  imports: [MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <div class="field"><label for="reason-text">{{ data.label }}</label>
        <textarea id="reason-text" class="input min-h-24" maxlength="500" #t (input)="text.set(t.value)"></textarea>
        @if (touched() && data.required !== false && !text().trim()) { <p class="field-error">Write a short reason.</p> }</div>
    </mat-dialog-content>
    <mat-dialog-actions align="end" class="gap-2">
      <button type="button" class="btn-ghost" (click)="ref.close()">Cancel</button>
      <button type="button" class="btn-primary" (click)="ok()">{{ data.confirm }}</button>
    </mat-dialog-actions>`,
})
export class ReasonDialog {
  protected readonly data = inject<ReasonData>(MAT_DIALOG_DATA);
  protected readonly ref = inject(MatDialogRef<ReasonDialog, string>);
  protected readonly text = signal('');
  protected readonly touched = signal(false);
  protected ok(): void { this.touched.set(true); if (data_required(this.data) && !this.text().trim()) return; this.ref.close(this.text().trim()); }
}

function data_required(d: ReasonData): boolean { return d.required !== false; }
