import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';

export interface ConfirmData {
  title: string;
  message: string;
  confirmLabel?: string;
  danger?: boolean;
}

@Component({
  selector: 'app-confirm-dialog',
  imports: [MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content><p class="text-sm">{{ data.message }}</p></mat-dialog-content>
    <mat-dialog-actions align="end" class="gap-2">
      <button type="button" class="rounded-lg px-4 py-2 text-sm hover:bg-brand/5" [mat-dialog-close]="false">Cancel</button>
      <button type="button" [mat-dialog-close]="true" cdkFocusInitial
              class="rounded-lg px-4 py-2 text-sm font-semibold text-white"
              [class]="data.danger ? 'bg-danger' : 'bg-brand'">{{ data.confirmLabel ?? 'Confirm' }}</button>
    </mat-dialog-actions>`,
})
export class ConfirmDialog {
  protected readonly data = inject<ConfirmData>(MAT_DIALOG_DATA);
}
