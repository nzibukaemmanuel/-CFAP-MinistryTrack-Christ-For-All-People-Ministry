import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** The official Christ For All People seal (Luke 19:10), cropped to a circle with a transparent background. */
@Component({
  selector: 'app-logo',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<img src="logo.png" [attr.width]="size()" [attr.height]="size()" alt="CFAP MinistryTrack logo" class="rounded-full" />`,
  host: { class: 'inline-flex' },
})
export class Logo {
  readonly size = input(36);
}
