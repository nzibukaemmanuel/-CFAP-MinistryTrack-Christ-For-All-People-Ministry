import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { EngagementApi } from './engagement.api';

export interface HumanAnswer { token: string; answer: string; }

/**
 * The anti-spam step of every public form: a small sum, plus a field that real people never see.
 * The parent reads the answer from `proof` (null until a sum has been loaded and answered) and calls `refresh()` after each submit,
 * because every sum works once.
 */
@Component({
  selector: 'app-human-check',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="field">
      <label [attr.for]="id">Quick check: {{ question() || 'loading…' }}</label>
      <div class="flex items-center gap-2">
        <input [id]="id" class="input w-28" inputmode="numeric" autocomplete="off" maxlength="3" [value]="answer()" (input)="type($any($event.target).value)" />
        <button type="button" class="text-sm underline" (click)="refresh()">New question</button>
      </div>
    </div>
    <!-- a hidden trap for automated form fillers; people never see or fill it -->
    <div aria-hidden="true" class="absolute -left-[9999px] h-0 w-0 overflow-hidden">
      <label>Website<input tabindex="-1" autocomplete="off" [value]="trap()" (input)="trap.set($any($event.target).value)" /></label>
    </div>`,
})
export class HumanCheck {
  private static next = 0;
  private readonly api = inject(EngagementApi);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly id = `hc-${HumanCheck.next++}`;
  protected readonly question = signal('');
  protected readonly answer = signal('');
  protected readonly trap = signal('');
  private token = '';

  constructor() { this.refresh(); }

  /** The sum and answer to send with the form, or null while the sum is missing or unanswered. */
  proof(): { challengeToken: string; challengeAnswer: string; website: string } | null {
    return this.token && this.answer().trim() ? { challengeToken: this.token, challengeAnswer: this.answer().trim(), website: this.trap() } : null;
  }

  refresh(): void {
    this.token = ''; this.answer.set(''); this.question.set('');
    this.api.challenge().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: c => { this.token = c.token; this.question.set(c.question); }, error: () => this.question.set('could not load, press “New question”') });
  }

  protected type(v: string): void { this.answer.set(v.replace(/\D/g, '')); }
}
