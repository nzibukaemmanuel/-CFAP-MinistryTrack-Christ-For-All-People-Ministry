import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** CFAP MinistryTrack logo concept: a cross (faith) with a rising track line (measured progress). */
@Component({
  selector: 'app-logo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg [attr.width]="size()" [attr.height]="size()" viewBox="0 0 48 48" role="img" aria-label="CFAP MinistryTrack logo">
      <rect width="48" height="48" rx="11" fill="var(--color-brand)"/>
      <path d="M21 9h6v11h11v6H27v13h-6V26H10v-6h11z" fill="#fff"/>
      <path d="M9 37l9-8 6 4 15-14" fill="none" stroke="var(--color-accent)" stroke-width="3.2"
            stroke-linecap="round" stroke-linejoin="round"/>
    </svg>`,
  host: { class: 'inline-flex' },
})
export class Logo {
  readonly size = input(36);
}
