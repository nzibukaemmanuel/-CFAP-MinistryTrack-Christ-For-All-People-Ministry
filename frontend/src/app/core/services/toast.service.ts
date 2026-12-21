import { Injectable, inject } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';

@Injectable({ providedIn: 'root' })
export class ToastService {
  private readonly bar = inject(MatSnackBar);

  success(message: string): void { this.bar.open(message, 'Dismiss', { duration: 4000, panelClass: 'toast-success' }); }
  error(message: string): void { this.bar.open(message, 'Dismiss', { duration: 7000, panelClass: 'toast-error' }); }
}
