import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-forbidden',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mx-auto mt-16 max-w-md text-center">
      <h2 class="text-xl font-bold">Access denied</h2>
      <p class="mt-2 text-muted">You do not have permission to view this page.</p>
      <a routerLink="/overview" class="btn-primary mt-6">Back to overview</a>
    </div>`,
})
export class Forbidden {}
